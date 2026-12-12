package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceViews.*;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import vn.phucvuban.staff.Employee;

@RestController
@RequestMapping("/api/v1")
class ServiceController {
    record PaymentSettings(String bin,String account) { }
    private final OrderService orders;
    private final BillingService bills;
    private final PaymentSettings payment;

    ServiceController(OrderService orders, BillingService bills, @Value("${app.payment.bin:}") String bin,
                      @Value("${app.payment.account:}") String account) {
        this.orders = orders;
        this.bills = bills;
        this.payment = bin.matches("[0-9]{6}") && account.matches("[a-zA-Z0-9]{1,19}") ?
            new PaymentSettings(bin,account) : new PaymentSettings("","");
    }

    @GetMapping("/tables")
    @PreAuthorize("hasAnyRole('PHUC_VU', 'LE_TAN', 'QUAN_LY')")
    public List<FloorTable> tables() { return orders.floor(false); }

    @GetMapping("/menu")
    @PreAuthorize("hasRole('PHUC_VU')")
    public List<MenuItem> menu() { return orders.menu(); }

    @GetMapping("/orders/{id}")
    @PreAuthorize("hasRole('PHUC_VU')")
    public OrderView order(@PathVariable long id) { return orders.detail(id); }

    @GetMapping("/orders/{id}/kitchen-slips") @PreAuthorize("hasRole('PHUC_VU')")
    public List<KitchenSlip> slips(@PathVariable long id,@AuthenticationPrincipal Employee actor) { return orders.slips(id,actor); }

    @PostMapping("/tables/{id}/open")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('PHUC_VU')")
    public OrderView open(@PathVariable String id, @Valid @RequestBody OrderService.OpenTable guests,
                          @AuthenticationPrincipal Employee actor) { return orders.open(id, guests, actor); }

    @PostMapping("/orders/{id}/send")
    @PreAuthorize("hasRole('PHUC_VU')")
    public BatchResult send(@PathVariable long id, @Valid @RequestBody OrderService.SendBatch command,
                            @AuthenticationPrincipal Employee actor) { return orders.send(id, command, actor); }

    @GetMapping("/kitchen")
    @PreAuthorize("hasRole('BEP')")
    public List<LineView> kitchen(@RequestParam(defaultValue="false") boolean history) { return orders.kitchen(history); }

    @PostMapping("/kitchen/orders/{orderId}/lines/{lineId}/cook")
    @PreAuthorize("hasRole('BEP')")
    public ActionResult cook(@PathVariable long orderId, @PathVariable long lineId,
                             @Valid @RequestBody OrderService.KitchenCommand command,
                             @AuthenticationPrincipal Employee actor) { return orders.cook(orderId, lineId, command, actor); }

    @PostMapping("/orders/{orderId}/lines/{lineId}/deliver")
    @PreAuthorize("hasRole('PHUC_VU')")
    public LineView deliver(@PathVariable long orderId, @PathVariable long lineId, @AuthenticationPrincipal Employee actor) {
        return orders.deliver(orderId, lineId, actor);
    }

    @PostMapping("/orders/{id}/request-payment")
    @PreAuthorize("hasRole('PHUC_VU')")
    public OrderView requestPayment(@PathVariable long id, @AuthenticationPrincipal Employee actor) {
        return orders.requestPayment(id, actor);
    }

    @PostMapping("/tables/{id}/clean")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('PHUC_VU')")
    public void clean(@PathVariable String id, @AuthenticationPrincipal Employee actor) { orders.clean(id, actor); }

    @GetMapping("/checkout")
    @PreAuthorize("hasRole('THU_NGAN')")
    public List<FloorTable> checkout() { return orders.floor(true); }

    @GetMapping("/payment-settings") @PreAuthorize("hasAnyRole('THU_NGAN','QUAN_LY')")
    public PaymentSettings payment() { return payment; }

    @GetMapping("/invoices/{id}/draft") @PreAuthorize("hasRole('THU_NGAN')")
    public BillView draft(@PathVariable long id) { return bills.draftView(id); }

    @PostMapping("/orders/{id}/invoice")
    @PreAuthorize("hasRole('THU_NGAN')")
    public BillView quote(@PathVariable long id) { return bills.quote(id); }

    @PostMapping("/invoices/{id}/collect-cash")
    @PreAuthorize("hasRole('THU_NGAN')")
    public PaidBill collect(@PathVariable long id, @Valid @RequestBody BillingService.CollectCash data,
                            @AuthenticationPrincipal Employee actor) {
        return bills.collect(id, new BillingService.Collect(data.revision(),data.tendered(),0,false,null,null,null,null), actor);
    }

    @PostMapping("/invoices/{id}/collect") @PreAuthorize("hasRole('THU_NGAN')")
    public PaidBill collectMixed(@PathVariable long id, @Valid @RequestBody BillingService.Collect data,
        @AuthenticationPrincipal Employee actor) { return bills.collect(id,data,actor); }

    @PostMapping("/invoices/{id}/replacement") @PreAuthorize("hasRole('THU_NGAN')")
    public BillView replacement(@PathVariable long id) { return bills.replacement(id); }

    @PostMapping("/orders/{id}/reopen") @PreAuthorize("hasRole('THU_NGAN')")
    public void reopen(@PathVariable long id, @AuthenticationPrincipal Employee actor) { bills.reopen(id,actor); }

    @GetMapping("/invoices")
    @PreAuthorize("hasAnyRole('THU_NGAN', 'QUAN_LY')")
    public List<BillSummary> receipts() { return bills.receipts(); }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAnyRole('THU_NGAN', 'QUAN_LY')")
    public BillView receipt(@PathVariable long id) { return bills.receipt(id); }
}
