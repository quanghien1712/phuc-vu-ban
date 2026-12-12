package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceData.*;
import static vn.phucvuban.service.ServiceEvents.Topic.*;
import static vn.phucvuban.service.ServiceViews.*;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Email;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.web.ApiProblem;

@Service
class BillingService {
    private static final BigDecimal FEE = new BigDecimal("0.05");
    private static final BigDecimal VAT = new BigDecimal("0.08");
    private static final long MAX_AMOUNT = 999_999_999_999L;

    record CollectCash(@NotBlank @Pattern(regexp = "[a-f0-9]{64}") String revision,
                       @Min(value = 1, message = "Nhập số tiền khách đưa.") @Max(MAX_AMOUNT) long tendered) { }
    record Collect(@NotBlank @Pattern(regexp = "[a-f0-9]{64}") String revision, @Min(0) @Max(MAX_AMOUNT) long tendered,
                   @Min(0) @Max(MAX_AMOUNT) long transfer, boolean confirmedTransfer, @Size(max=30) String taxId,
                   @Size(max=255) String company, @Size(max=255) String address, @Email @Size(max=254) String email) { }
    record Totals(BigDecimal subtotal, BigDecimal fee, BigDecimal discount, BigDecimal tax, BigDecimal total) { }

    private final ServiceRepository repository;
    private final ServiceEvents events;
    private final Clock clock;
    private final Promotions promotions;

    BillingService(ServiceRepository repository, ServiceEvents events, Clock clock, Promotions promotions) {
        this.repository = repository;
        this.events = events;
        this.clock = clock;
        this.promotions = promotions;
    }

    // UC20, BR07, BR10 and BR13.
    @Transactional
    BillView quote(long orderId) {
        DiningOrder order = repository.order(orderId, true);
        OrderService.requireOpen(order);
        requireWaiting(repository.lockTable(order.tableId));
        List<BillLine> lines = billable(orderId);
        Invoice invoice = repository.liveInvoice(orderId).orElseGet(Invoice::new);
        if (invoice.state == InvoiceState.DA_THANH_TOAN) throw alreadyPaid();
        invoice.orderId = orderId;
        invoice.state = InvoiceState.TAM_TINH;
        priced(invoice, lines, invoice.discount == null ? BigDecimal.ZERO : invoice.discount);
        if (invoice.id == null) repository.persist(invoice);
        if (!repository.billLines(invoice.id).equals(lines)) repository.replaceBillLines(invoice.id, lines);
        return view(order, invoice, lines);
    }

    // UC19. The order lock is acquired before reading invoice state or changing tables.
    @Transactional
    PaidBill collect(long invoiceId, Collect input, Employee actor) {
        long orderId = repository.invoiceOrderId(invoiceId);
        DiningOrder order = repository.order(orderId, true);
        Invoice invoice = repository.invoice(invoiceId);
        if (invoice.state == InvoiceState.DA_THANH_TOAN) throw alreadyPaid();
        if (invoice.state != InvoiceState.TAM_TINH) {
            throw ApiProblem.conflict("INVOICE_UNAVAILABLE", "Hóa đơn này không còn ở trạng thái Tạm tính.");
        }
        if (repository.pendingDiscount(invoiceId)) throw ApiProblem.conflict("DISCOUNT_PENDING","Ưu đãi đang chờ duyệt. Hãy chờ quyết định hoặc rút yêu cầu trước khi thu.");
        boolean replacement = invoice.replaces != null;
        List<DiningTable> group = replacement ? List.of() : repository.lockTableGroup(order.tableId);
        if (!replacement) {
            OrderService.requireOpen(order);
            requireWaiting(group.stream().filter(table -> order.tableId.equals(table.id)).findFirst().orElseThrow());
        }
        List<BillLine> quoted = repository.billLines(invoiceId);
        List<BillLine> current = replacement ? quoted : billable(orderId);
        if (invoice.promotionId != null && !promotions.evaluate(invoice.promotionId,invoice.voucher,order,invoice.subtotal,true).discount().equals(invoice.discount)) {
            throw ApiProblem.conflict("PROMOTION_CHANGED", "Ưu đãi đã thay đổi. Hãy bỏ mã và đối chiếu lại tạm tính.");
        }
        var currentTotals = totals(current, invoice.discount);
        if (!input.revision().equals(revision(invoice, quoted)) || !quoted.equals(current) ||
            !invoice.total.equals(currentTotals.total())) {
            throw ApiProblem.conflict("QUOTE_CHANGED", "Hóa đơn đã thay đổi. Hãy lập lại tạm tính và đối chiếu với khách.");
        }
        long due = invoice.total.longValueExact();
        if (input.transfer() > due || input.transfer() > 0 && !input.confirmedTransfer() || input.tendered() < due - input.transfer()
            || input.transfer() == due && input.tendered() > 0) {
            throw ApiProblem.invalid("PAYMENT_AMOUNT", "Kiểm tra hai khoản thực thu và xác nhận đã nhận chuyển khoản.");
        }
        if (java.util.stream.Stream.of(input.taxId(),input.company(),input.address(),input.email()).anyMatch(s -> Reservations.blank(s)!=null)) {
            if (java.util.stream.Stream.of(input.taxId(),input.company(),input.address(),input.email()).anyMatch(s -> Reservations.blank(s)==null)) {
                throw ApiProblem.invalid("E_INVOICE_FIELDS","Nhập đủ mã số thuế, tên, địa chỉ và email doanh nghiệp.");
            }
            invoice.taxId=input.taxId().strip(); invoice.company=input.company().strip(); invoice.address=input.address().strip(); invoice.email=input.email().strip();
        }

        Instant now = clock.instant();
        invoice.state = InvoiceState.DA_THANH_TOAN;
        invoice.cash = BigDecimal.valueOf(due - input.transfer());
        invoice.transfer = BigDecimal.valueOf(input.transfer());
        invoice.paymentMethod = input.transfer() == 0 ? "TIEN_MAT" : input.transfer() == due ? "CHUYEN_KHOAN" : "KET_HOP";
        invoice.cashier = actor.id();
        invoice.paidAt = now;
        if (!replacement) { order.state = OrderState.DA_THANH_TOAN; order.closedAt = now; }
        for (DiningTable table : group) {
            table.state = TableState.DANG_DON;
            table.mainTable = null;
        }
        repository.audit(actor.id(), now, "THU_TIEN", "HOA_DON", Long.toString(invoiceId));
        events.changed(FLOOR, CHECKOUT);
        return new PaidBill(view(order, invoice, current), input.tendered() - (due - input.transfer()));
    }

    @Transactional
    public BillView replacement(long originalId) {
        var order = repository.order(repository.invoiceOrderId(originalId),true);
        var original = repository.invoice(originalId);
        if (original.state != InvoiceState.DA_HUY || original.paidAt == null) throw ApiProblem.conflict("REPLACEMENT","Chỉ thay thế hóa đơn đã thu và đã hủy.");
        var prior=repository.replacement(originalId);
        if (prior.isPresent()) return view(order,prior.get(),repository.billLines(prior.get().id));
        if (repository.liveInvoice(order.id).isPresent()) throw ApiProblem.conflict("ACTIVE_INVOICE","Order đã có chứng từ còn hiệu lực.");
        var lines=repository.billLines(originalId);
        var next=new Invoice(); next.orderId=order.id; next.replaces=originalId; next.state=InvoiceState.TAM_TINH;
        priced(next,lines,BigDecimal.ZERO); repository.persist(next); repository.replaceBillLines(next.id,lines);
        return view(order,next,lines);
    }

    @Transactional
    public void reopen(long orderId, Employee actor) {
        var order=repository.order(orderId,true);
        OrderService.requireOpen(order);
        var table=repository.lockTable(order.tableId);
        requireWaiting(table);
        repository.liveInvoice(orderId).filter(i->i.state==InvoiceState.TAM_TINH).ifPresent(i -> i.state=InvoiceState.DA_HUY);
        table.state=TableState.CO_KHACH;
        repository.audit(actor.id(),clock.instant(),"QUAY_LAI_PHUC_VU","ORDER",Long.toString(orderId));
        events.changed(FLOOR,CHECKOUT);
    }

    @Transactional(readOnly = true)
    BillView receipt(long invoiceId) {
        Invoice invoice = repository.invoice(invoiceId);
        if (invoice.paidAt == null) {
            throw ApiProblem.conflict("INVOICE_UNPAID", "Hóa đơn chưa được thanh toán.");
        }
        return view(repository.order(invoice.orderId, false), invoice, repository.billLines(invoiceId));
    }

    @Transactional(readOnly = true)
    BillView draftView(long id) {
        var invoice=repository.invoice(id);
        return view(repository.order(invoice.orderId,false),invoice,repository.billLines(id));
    }

    @Transactional(readOnly = true)
    List<BillSummary> receipts() { return repository.paidBills(); }

    static Totals totals(List<BillLine> lines, BigDecimal discount) {
        BigDecimal subtotal = lines.stream().map(line -> BigDecimal.valueOf(line.amount())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal fee = subtotal.multiply(FEE).setScale(0, RoundingMode.HALF_UP);
        BigDecimal taxable = subtotal.add(fee).subtract(discount);
        BigDecimal tax = taxable.multiply(VAT).setScale(0, RoundingMode.HALF_UP);
        BigDecimal total = taxable.add(tax);
        if (total.compareTo(BigDecimal.valueOf(MAX_AMOUNT)) > 0) {
            throw ApiProblem.invalid("AMOUNT_LIMIT", "Tổng hóa đơn vượt giới hạn cho phép.");
        }
        return new Totals(subtotal, fee, discount, tax, total);
    }

    static void priced(Invoice invoice, List<BillLine> lines, BigDecimal discount) {
        var calculated=totals(lines,discount);
        invoice.subtotal=calculated.subtotal(); invoice.serviceFee=calculated.fee(); invoice.discount=calculated.discount();
        invoice.vat=calculated.tax(); invoice.total=calculated.total();
    }

    private List<BillLine> billable(long orderId) {
        List<DishLine> lines = repository.lines(orderId);
        OrderService.requireReadyToPay(lines);
        List<BillLine> served = lines.stream().filter(line -> line.state == LineState.DA_PHUC_VU)
            .map(line -> new BillLine(line.id, line.dish.name, line.quantity, line.unitPrice.longValueExact(),
                line.amount().longValueExact())).toList();
        if (served.isEmpty()) throw ApiProblem.conflict("NO_BILLABLE_ITEMS", "Order chưa có món Đã phục vụ để lập hóa đơn.");
        return served;
    }

    BillView view(DiningOrder order, Invoice bill, List<BillLine> lines) {
        return new BillView(bill.id, order.id, order.tableId, order.guests, bill.state, lines, bill.subtotal.longValueExact(),
            bill.serviceFee.longValueExact(), bill.discount.longValueExact(), bill.vat.longValueExact(), bill.total.longValueExact(),
            revision(bill, lines), bill.cash == null ? null : bill.cash.longValueExact(), bill.paidAt,
            bill.cashier == null ? null : repository.employeeName(bill.cashier), bill.transfer == null ? null : bill.transfer.longValueExact(),
            bill.paymentMethod,bill.replaces,bill.taxId,bill.company,bill.address,bill.email);
    }

    private static String revision(Invoice bill, List<BillLine> lines) {
        StringBuilder data = new StringBuilder().append(bill.id).append(':').append(bill.total.toPlainString());
        for (BillLine line : lines) {
            data.append(';').append(line.lineId()).append(':').append(line.quantity()).append(':').append(line.amount());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 unavailable", unavailable);
        }
    }

    private static void requireWaiting(DiningTable table) {
        if (table.state != TableState.CHO_THANH_TOAN) {
            throw ApiProblem.conflict("TABLE_NOT_CHECKING_OUT", "Bàn không còn Chờ thanh toán.");
        }
    }

    private static ApiProblem alreadyPaid() {
        return ApiProblem.conflict("INVOICE_ALREADY_PAID", "Hóa đơn đã thu. Mở lịch sử để xem bản đã lưu.");
    }
}
