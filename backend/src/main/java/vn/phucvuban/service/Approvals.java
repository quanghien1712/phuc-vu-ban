package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceData.*;
import static vn.phucvuban.service.ServiceEvents.Topic.*;
import static vn.phucvuban.service.ServiceViews.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.staff.Role;
import vn.phucvuban.web.ApiProblem;

@Service
class Approvals {
    enum Kind { HUY_MON, MIEN_PHI, GIAM_GIA, HUY_HOA_DON, BO_VE, DONG_KHONG_THU_TIEN }
    record LineChange(@NotNull UUID id, @Min(1) int quantity, boolean complimentary, @NotBlank @Size(max=255) String reason) { }
    record LineResult(Long requestId, Long remainingLine) { }
    record CloseOrder(@NotBlank @Size(max=255) String reason, boolean walkedOut) { }
    record Discount(@Size(max=50) String code) { }
    record DiscountResult(Long requestId, BillView bill) { }
    record Decision(boolean approved,@NotBlank @Size(max=255) String reason) { }
    record Request(long id, Kind kind, long orderId, String tableId, Long lineId, String dish, Long invoiceId,
                   Long amount, Integer quantity, Integer originalQuantity, String reason, String state, String decision,
                   long requesterId, String requester, String decider, OffsetDateTime created) { }
    record RequestLine(String name,int quantity,LineState state) { }
    private final JdbcClient sql;
    private final ServiceRepository store;
    private final BillingService bills;
    private final Promotions promotions;
    private final ServiceEvents events;
    private final Clock clock;
    private final ObjectMapper json;

    Approvals(JdbcClient sql,ServiceRepository store,BillingService bills,Promotions promotions,ServiceEvents events,Clock clock,ObjectMapper json) {
        this.sql=sql; this.store=store; this.bills=bills; this.promotions=promotions; this.events=events; this.clock=clock; this.json=json;
    }

    @Transactional(readOnly=true)
    public List<Request> list(Employee actor, Long orderId) {
        return rows("where (:manager or q.nguoi_yeu_cau=:actor) and (cast(:order as bigint) is null or q.ma_order=:order) " +
            "order by (q.trang_thai='CHO_DUYET') desc,q.ma_yeu_cau desc limit 150")
            .param("manager",actor.role()==Role.QUAN_LY).param("actor",actor.id()).param("order",orderId).query(Approvals::request).list();
    }

    @Transactional
    public LineResult line(long orderId,long id,LineChange input,Employee actor) {
        var order=store.order(orderId,true);
        var payload=json.valueToTree(Map.of("order",Long.toString(orderId),"line",Long.toString(id),"input",input));
        var previous=store.action(input.id());
        if(previous.isPresent()) {
            var saved=previous.get();
            if(saved.actor()!=actor.id() || !saved.input().equals(payload)) throw ApiProblem.conflict("COMMAND_CONFLICT","Mã thao tác đã dùng.");
            return json.convertValue(saved.result(),LineResult.class);
        }
        OrderService.requireOpen(order);
        if(store.lockTable(order.tableId).state!=TableState.CO_KHACH) throw ApiProblem.conflict("TABLE_NOT_ACTIVE","Bàn phải đang Có khách.");
        var line=store.line(orderId,id);
        if(input.quantity()>line.quantity) throw ApiProblem.invalid("QUANTITY","Số lượng yêu cầu vượt quá dòng món.");
        Long requestId=null, remaining=null;
        if(input.complimentary()) {
            if(line.state!=LineState.XONG && line.state!=LineState.DA_PHUC_VU) throw invalidLine();
            requestId=create(Kind.MIEN_PHI,orderId,id,null,input.quantity(),line.quantity,null,null,actor,input.reason());
        } else if(line.state==LineState.DANG_LAM) {
            requestId=create(Kind.HUY_MON,orderId,id,null,input.quantity(),line.quantity,null,null,actor,input.reason());
        } else if(line.state==LineState.CHO) {
            remaining=finishLine(line,input.quantity(),LineState.DA_HUY,input.reason());
            store.audit(actor.id(),clock.instant(),"HUY_MON","CHI_TIET_ORDER",Long.toString(id),input.reason());
        } else throw invalidLine();
        var result=new LineResult(requestId,remaining);
        store.saveAction(orderId,id,input.id(),actor.id(),payload,result);
        if(requestId!=null) sql.sql("update tac_vu_dong_mon set ma_yeu_cau=:request where ma_tac_vu=:id")
            .param("request",requestId).param("id",input.id()).update();
        events.changed(FLOOR,KITCHEN,CHECKOUT);
        return result;
    }

    @Transactional
    public long closeRequest(long orderId,CloseOrder input,Employee actor) {
        var order=store.order(orderId,true);
        var kind=input.walkedOut()?Kind.BO_VE:Kind.DONG_KHONG_THU_TIEN;
        BigDecimal amount=validateClose(order,kind,actor.role()==Role.PHUC_VU);
        return create(kind,orderId,null,null,null,store.lines(orderId).size(),input.walkedOut()?amount:null,null,actor,input.reason());
    }

    @Transactional(readOnly=true)
    public List<RequestLine> context(long id) {
        var request=find(id);
        return store.lines(request.orderId()).stream().map(line->new RequestLine(line.dish.name,line.quantity,line.state)).toList();
    }

    @Transactional
    public long shortage(long orderId,long lineId,String reason,Employee actor) {
        OrderService.requireOpen(store.order(orderId,true));
        var line=store.line(orderId,lineId);
        if(line.state!=LineState.DANG_LAM) throw invalidLine();
        return create(Kind.HUY_MON,orderId,lineId,null,line.quantity,line.quantity,null,null,actor,reason);
    }

    @Transactional
    public long cancelInvoice(long invoiceId,String reason,Employee actor) {
        long orderId=store.invoiceOrderId(invoiceId);
        store.order(orderId,true);
        if(store.invoice(invoiceId).state!=InvoiceState.DA_THANH_TOAN) throw ApiProblem.conflict("INVOICE_STATE","Chỉ đề nghị hủy hóa đơn đã thu.");
        return create(Kind.HUY_HOA_DON,orderId,null,invoiceId,null,null,null,null,actor,reason);
    }

    @Transactional
    public DiscountResult discount(long invoiceId,String code,Employee actor) {
        var order=store.order(store.invoiceOrderId(invoiceId),true);
        var bill=store.invoice(invoiceId);
        draft(bill);
        var lines=store.billLines(invoiceId);
        if (pendingDiscount(invoiceId)) throw ApiProblem.conflict("DISCOUNT_PENDING","Rút yêu cầu giảm giá hiện tại trước khi đổi mã.");
        if(Reservations.blank(code)==null) {
            apply(bill,lines,null);
            return new DiscountResult(null,bills.view(order,bill,lines));
        }
        var offer=promotions.byCode(code,order,bill.subtotal,false);
        if(offer.discount().compareTo(bill.subtotal.movePointLeft(1))>0) {
            long id=create(Kind.GIAM_GIA,order.id,null,invoiceId,null,null,offer.discount(),offer,actor,"Áp dụng " + code.strip());
            return new DiscountResult(id,bills.view(order,bill,lines));
        }
        apply(bill,lines,offer); events.changed(CHECKOUT);
        return new DiscountResult(null,bills.view(order,bill,lines));
    }

    @Transactional
    public void decide(long id,Decision input,Employee actor,boolean withdrawal) {
        var before=find(id);
        var order=store.order(before.orderId(),true);
        var request=find(id);
        if(withdrawal && (request.requesterId()!=actor.id() || request.kind()!=Kind.GIAM_GIA)) {
            throw new ApiProblem(org.springframework.http.HttpStatus.FORBIDDEN,"WITHDRAW_FORBIDDEN","Chỉ rút đề nghị giảm giá do bạn gửi.");
        }
        if(!request.state().equals("CHO_DUYET")) throw ApiProblem.conflict("REQUEST_DECIDED","Yêu cầu đã được xử lý.");
        if(input.approved() && !withdrawal) applyApproval(order,request,input.reason());
        if(!input.approved() && !withdrawal && request.kind()==Kind.GIAM_GIA) {
            var bill=store.invoice(request.invoiceId());
            if(bill.state==InvoiceState.TAM_TINH) apply(bill,store.billLines(bill.id),null);
        }
        String state=withdrawal?"DA_HUY":input.approved()?"DA_DUYET":"TU_CHOI";
        sql.sql("""
            update yeu_cau_duyet set trang_thai=:state,nguoi_duyet=:actor,ly_do_quyet_dinh=:reason,thoi_gian_duyet=:at
            where ma_yeu_cau=:id
            """).param("state",state).param("actor",actor.id()).param("reason",input.reason().strip())
            .param("at",OffsetDateTime.now(clock)).param("id",id).update();
        store.audit(actor.id(),clock.instant(),state,"YEU_CAU_DUYET",Long.toString(id),input.reason());
        events.changed(FLOOR,KITCHEN,CHECKOUT);
    }

    private void applyApproval(DiningOrder order,Request request,String reason) {
        switch(request.kind()) {
            case HUY_MON, MIEN_PHI -> {
                OrderService.requireOpen(order);
                var line=store.line(order.id,request.lineId());
                boolean cancel=request.kind()==Kind.HUY_MON;
                if(line.quantity!=request.originalQuantity() || (cancel?line.state!=LineState.DANG_LAM:
                    line.state!=LineState.XONG && line.state!=LineState.DA_PHUC_VU)) throw invalidLine();
                finishLine(line,request.quantity(),cancel?LineState.DA_HUY:LineState.MIEN_PHI,reason);
            }
            case GIAM_GIA -> {
                var bill=store.invoice(request.invoiceId()); draft(bill);
                var offer=sql.sql("select ma_khuyen_mai,ma_voucher from yeu_cau_duyet where ma_yeu_cau=:id").param("id",request.id())
                    .query((r,n)->promotions.evaluate(r.getLong(1),r.getString(2),order,bill.subtotal,true)).single();
                if(offer.discount().longValueExact()!=request.amount()) throw ApiProblem.conflict("DISCOUNT_CHANGED","Số tiền đề nghị đã thay đổi.");
                apply(bill,store.billLines(bill.id),offer);
            }
            case HUY_HOA_DON -> {
                var bill=store.invoice(request.invoiceId());
                if(bill.state!=InvoiceState.DA_THANH_TOAN) throw ApiProblem.conflict("INVOICE_STATE","Hóa đơn đã thay đổi trạng thái.");
                bill.state=InvoiceState.DA_HUY;
            }
            case BO_VE, DONG_KHONG_THU_TIEN -> {
                order.lost=validateClose(order,request.kind(),request.originalQuantity()!=null && request.originalQuantity()==0);
                order.state=request.kind()==Kind.BO_VE?OrderState.BO_VE:OrderState.DONG_KHONG_THU_TIEN;
                order.closedAt=clock.instant();
                store.liveInvoice(order.id).filter(b->b.state==InvoiceState.TAM_TINH).ifPresent(b->b.state=InvoiceState.DA_HUY);
                for(var table:store.lockTableGroup(order.tableId)) { table.state=TableState.DANG_DON; table.mainTable=null; }
            }
        }
    }

    private BigDecimal validateClose(DiningOrder order,Kind kind,boolean waiter) {
        OrderService.requireOpen(order);
        var table=store.lockTable(order.tableId);
        var lines=store.lines(order.id);
        OrderService.requireReadyToPay(lines);
        var served=lines.stream().filter(l->l.state==LineState.DA_PHUC_VU).toList();
        if(kind==Kind.BO_VE && table.state==TableState.CHO_THANH_TOAN && !served.isEmpty()) {
            var amounts=served.stream().map(l->new BillLine(l.id,l.dish.name,l.quantity,l.unitPrice.longValueExact(),l.amount().longValueExact())).toList();
            var discount=store.liveInvoice(order.id).map(b->b.discount).orElse(BigDecimal.ZERO);
            return BillingService.totals(amounts,discount).total();
        }
        if(kind==Kind.DONG_KHONG_THU_TIEN && served.isEmpty() &&
            (waiter && lines.isEmpty() && table.state==TableState.CO_KHACH || !waiter && !lines.isEmpty() && table.state==TableState.CHO_THANH_TOAN)) {
            return BigDecimal.ZERO;
        }
        throw ApiProblem.conflict("CLOSE_CONDITIONS","Order chưa đủ điều kiện cho loại đóng đã chọn.");
    }

    private long create(Kind kind,long order,Long line,Long invoice,Integer quantity,Integer original,BigDecimal amount,
                        Promotions.Offer offer,Employee actor,String reason) {
        long id=sql.sql("""
            insert into yeu_cau_duyet(loai,ma_order,ma_chi_tiet,ma_hoa_don,so_luong,so_luong_ban_dau,tien_giam_de_xuat,
              ma_khuyen_mai,ma_voucher,nguoi_yeu_cau,ly_do,thoi_gian_yeu_cau)
            values (:kind,:order,:line,:invoice,:quantity,:original,:amount,:program,:voucher,:actor,:reason,:at) returning ma_yeu_cau
            """).param("kind",kind.name()).param("order",order).param("line",line).param("invoice",invoice)
            .param("quantity",quantity).param("original",original).param("amount",amount).param("program",offer==null?null:offer.id())
            .param("voucher",offer==null?null:offer.voucher()).param("actor",actor.id()).param("reason",reason.strip())
            .param("at",OffsetDateTime.now(clock)).query(Long.class).single();
        store.audit(actor.id(),clock.instant(),"GUI_YEU_CAU","YEU_CAU_DUYET",Long.toString(id),reason);
        events.changed(FLOOR,KITCHEN,CHECKOUT);
        return id;
    }

    private Long finishLine(DishLine line,int quantity,LineState target,String reason) {
        Long remainder=null;
        if(quantity<line.quantity) {
            var other=new DishLine(); other.orderId=line.orderId; other.dish=line.dish; other.quantity=line.quantity-quantity;
            other.unitPrice=line.unitPrice; other.note=line.note; other.state=line.state; other.addedBy=line.addedBy; other.addedAt=line.addedAt;
            other.startedBy=line.startedBy; other.startedAt=line.startedAt; other.completedBy=line.completedBy; other.completedAt=line.completedAt;
            other.deliveredBy=line.deliveredBy; other.deliveredAt=line.deliveredAt; other.replaces=line.replaces;
            store.persist(other); remainder=other.id;
        }
        line.quantity=quantity; line.state=target; line.cancellationReason=reason.strip();
        return remainder;
    }

    boolean pendingDiscount(long invoiceId) {
        return sql.sql("select exists(select 1 from yeu_cau_duyet where ma_hoa_don=:id and loai='GIAM_GIA' and trang_thai='CHO_DUYET')")
            .param("id",invoiceId).query(Boolean.class).single();
    }
    private static void apply(Invoice bill,List<BillLine> lines,Promotions.Offer offer) {
        BillingService.priced(bill,lines,offer==null?BigDecimal.ZERO:offer.discount());
        bill.promotionId=offer==null?null:offer.id(); bill.voucher=offer==null?null:offer.voucher();
    }
    private static void draft(Invoice bill) {
        if(bill.state!=InvoiceState.TAM_TINH) throw ApiProblem.conflict("INVOICE_LOCKED","Chỉ áp dụng ưu đãi trên hóa đơn tạm tính.");
    }
    private static ApiProblem invalidLine() { return ApiProblem.conflict("LINE_CHANGED","Trạng thái hoặc số lượng món không còn phù hợp."); }
    private Request find(long id) {
        return rows("where q.ma_yeu_cau=:id").param("id",id).query(Approvals::request).optional()
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy yêu cầu."));
    }
    private JdbcClient.StatementSpec rows(String filter) {
        return sql.sql("""
            select q.*,o.ma_ban,m.ten_mon,e.ho_ten as nguoi_gui_text,d.ho_ten as nguoi_duyet_text
            from yeu_cau_duyet q join orders o on o.ma_order=q.ma_order join nhan_vien e on e.ma_nhan_vien=q.nguoi_yeu_cau
            left join nhan_vien d on d.ma_nhan_vien=q.nguoi_duyet left join chi_tiet_order l on l.ma_chi_tiet=q.ma_chi_tiet
            left join mon_an m on m.ma_mon=l.ma_mon
            """ + filter);
    }
    private static Request request(java.sql.ResultSet r,int index) throws java.sql.SQLException {
        BigDecimal amount = r.getBigDecimal("tien_giam_de_xuat");
        return new Request(r.getLong("ma_yeu_cau"),Kind.valueOf(r.getString("loai")),r.getLong("ma_order"),r.getString("ma_ban"),
            r.getObject("ma_chi_tiet",Long.class),r.getString("ten_mon"),r.getObject("ma_hoa_don",Long.class),
            amount == null ? null : amount.longValueExact(),r.getObject("so_luong",Integer.class),r.getObject("so_luong_ban_dau",Integer.class),
            r.getString("ly_do"),r.getString("trang_thai"),r.getString("ly_do_quyet_dinh"),r.getLong("nguoi_yeu_cau"),
            r.getString("nguoi_gui_text"),r.getString("nguoi_duyet_text"),r.getObject("thoi_gian_yeu_cau",OffsetDateTime.class));
    }
}

@RestController @RequestMapping("/api/v1")
class ApprovalsController {
    private final Approvals service;
    ApprovalsController(Approvals service) { this.service=service; }
    @GetMapping("/requests") @PreAuthorize("hasAnyRole('QUAN_LY','PHUC_VU','THU_NGAN')")
    public List<Approvals.Request> list(@RequestParam(required=false) Long orderId,@AuthenticationPrincipal Employee actor) { return service.list(actor,orderId); }
    @GetMapping("/requests/{id}/context") @PreAuthorize("hasRole('QUAN_LY')")
    public List<Approvals.RequestLine> context(@PathVariable long id) { return service.context(id); }
    @PostMapping("/orders/{order}/lines/{id}/adjust") @PreAuthorize("hasRole('PHUC_VU')")
    public Approvals.LineResult adjust(@PathVariable long order,@PathVariable long id,@Valid @RequestBody Approvals.LineChange input,
                                      @AuthenticationPrincipal Employee actor) { return service.line(order,id,input,actor); }
    @PostMapping("/orders/{id}/close-request") @PreAuthorize("hasAnyRole('PHUC_VU','THU_NGAN')")
    public long close(@PathVariable long id,@Valid @RequestBody Approvals.CloseOrder input,@AuthenticationPrincipal Employee actor) { return service.closeRequest(id,input,actor); }
    @PostMapping("/kitchen/orders/{order}/lines/{id}/shortage") @PreAuthorize("hasRole('BEP')")
    public long shortage(@PathVariable long order,@PathVariable long id,@Valid @RequestBody Reservations.Reason input,
                         @AuthenticationPrincipal Employee actor) { return service.shortage(order,id,input.reason(),actor); }
    @PostMapping("/invoices/{id}/cancel-request") @PreAuthorize("hasAnyRole('THU_NGAN','QUAN_LY')")
    public long cancel(@PathVariable long id,@Valid @RequestBody Reservations.Reason input,@AuthenticationPrincipal Employee actor) { return service.cancelInvoice(id,input.reason(),actor); }
    @PostMapping("/invoices/{id}/discount") @PreAuthorize("hasRole('THU_NGAN')")
    public Approvals.DiscountResult discount(@PathVariable long id,@Valid @RequestBody Approvals.Discount input,@AuthenticationPrincipal Employee actor) { return service.discount(id,input.code(),actor); }
    @PostMapping("/requests/{id}/decision") @PreAuthorize("hasRole('QUAN_LY')")
    public void decide(@PathVariable long id,@Valid @RequestBody Approvals.Decision input,@AuthenticationPrincipal Employee actor) { service.decide(id,input,actor,false); }
    @PostMapping("/requests/{id}/withdraw") @PreAuthorize("hasRole('THU_NGAN')")
    public void withdraw(@PathVariable long id,@Valid @RequestBody Reservations.Reason input,@AuthenticationPrincipal Employee actor) { service.decide(id,new Approvals.Decision(false,input.reason()),actor,true); }
}
