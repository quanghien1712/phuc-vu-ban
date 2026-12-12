package vn.phucvuban.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;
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
class Shifts {
    record Cashier(long id,String name) { }
    record Period(@NotNull OffsetDateTime from,@NotNull OffsetDateTime to,Long cashier,@Min(0) long opening,@Min(0) long counted,
                  @Size(max=255) String note) { }
    record Summary(long cash,long transfer,long discount,long count,List<Long> canceled,long difference,List<String> outstanding) { }
    record Closed(long id,OffsetDateTime from,OffsetDateTime to,long cashierId,String cashier,String manager,long opening,long cash,long transfer,
                  long discount,long count,long counted,long difference,String note,List<Long> canceled,String state) { }
    private final JdbcClient sql;
    private final ServiceRepository store;
    private final Clock clock;
    private final ServiceEvents events;

    Shifts(JdbcClient sql,ServiceRepository store,Clock clock,ServiceEvents events) { this.sql=sql; this.store=store; this.clock=clock; this.events=events; }

    public List<Cashier> cashiers(Employee actor) {
        return sql.sql("select ma_nhan_vien,ho_ten from nhan_vien where ma_vai_tro='THU_NGAN' and (:manager or ma_nhan_vien=:actor) order by ho_ten")
            .param("manager",actor.role()==Role.QUAN_LY).param("actor",actor.id()).query((r,n)->new Cashier(r.getLong(1),r.getString(2))).list();
    }
    @Transactional(readOnly=true)
    public Summary preview(Period period,Employee actor) { return totals(period,cashier(period,actor)); }

    @Transactional
    public long save(Period period,Employee actor,boolean confirm) {
        long cashier=cashier(period,actor);
        sql.sql("select ma_nhan_vien from nhan_vien where ma_nhan_vien=:id for update").param("id",cashier).query(Long.class).single();
        Summary values=totals(period,cashier);
        long id=sql.sql("""
            insert into bien_ban_chot_ca(bat_dau_ca,ket_thuc_ca,thu_ngan,quan_ly,quy_dau_ca,tien_mat_he_thong,tong_chuyen_khoan,
              tong_giam_gia,so_hoa_don_da_thu,tien_mat_thuc_dem,chenh_lech,ghi_chu,trang_thai,thoi_diem_chot)
            values (:from,:to,:cashier,:manager,:opening,:cash,:transfer,:discount,:count,:counted,:difference,:note,:state,:closed)
            on conflict(bat_dau_ca,ket_thuc_ca,thu_ngan) do update set quan_ly=excluded.quan_ly,
              quy_dau_ca=excluded.quy_dau_ca,tien_mat_he_thong=excluded.tien_mat_he_thong,tong_chuyen_khoan=excluded.tong_chuyen_khoan,
              tong_giam_gia=excluded.tong_giam_gia,so_hoa_don_da_thu=excluded.so_hoa_don_da_thu,tien_mat_thuc_dem=excluded.tien_mat_thuc_dem,
              chenh_lech=excluded.chenh_lech,ghi_chu=excluded.ghi_chu,trang_thai=excluded.trang_thai,thoi_diem_chot=excluded.thoi_diem_chot
            where bien_ban_chot_ca.trang_thai='CHO_CHOT' returning ma_bien_ban
            """).param("from",period.from()).param("to",period.to()).param("cashier",cashier).param("manager",confirm?actor.id():null)
            .param("opening",period.opening()).param("cash",values.cash()).param("transfer",values.transfer()).param("discount",values.discount())
            .param("count",values.count()).param("counted",period.counted()).param("difference",values.difference()).param("note",period.note())
            .param("state",confirm?"DA_CHOT":"CHO_CHOT").param("closed",confirm?OffsetDateTime.now(clock):null)
            .query(Long.class).optional().orElseThrow(()->ApiProblem.conflict("SHIFT_CLOSED","Biên bản ca đã chốt."));
        sql.sql("delete from hoa_don_huy_trong_ca where ma_bien_ban=:id").param("id",id).update();
        for(long canceled:values.canceled()) sql.sql("insert into hoa_don_huy_trong_ca values (:id,:bill)").param("id",id).param("bill",canceled).update();
        store.audit(actor.id(),clock.instant(),confirm?"CHOT_CA":"GUI_DOI_SOAT","BIEN_BAN",Long.toString(id),period.note());
        events.changed(ServiceEvents.Topic.CHECKOUT);
        return id;
    }

    public List<Closed> history(Employee actor) {
        return sql.sql("""
            select b.*,t.ho_ten as ten_thu_ngan,q.ho_ten as ten_quan_ly,
                array(select h.ma_hoa_don from hoa_don_huy_trong_ca h where h.ma_bien_ban=b.ma_bien_ban order by h.ma_hoa_don) as canceled
            from bien_ban_chot_ca b join nhan_vien t on t.ma_nhan_vien=b.thu_ngan left join nhan_vien q on q.ma_nhan_vien=b.quan_ly
            where (:manager or b.thu_ngan=:actor) order by b.ma_bien_ban desc limit 50
            """).param("manager",actor.role()==Role.QUAN_LY).param("actor",actor.id()).query((r,n)->new Closed(r.getLong("ma_bien_ban"),
                r.getObject("bat_dau_ca",OffsetDateTime.class),r.getObject("ket_thuc_ca",OffsetDateTime.class),r.getLong("thu_ngan"),r.getString("ten_thu_ngan"),
                r.getString("ten_quan_ly"),r.getLong("quy_dau_ca"),r.getLong("tien_mat_he_thong"),r.getLong("tong_chuyen_khoan"),
                r.getLong("tong_giam_gia"),r.getLong("so_hoa_don_da_thu"),r.getLong("tien_mat_thuc_dem"),r.getLong("chenh_lech"),
                r.getString("ghi_chu"),List.of((Long[]) r.getArray("canceled").getArray()),r.getString("trang_thai"))).list();
    }

    private Summary totals(Period period,long cashier) {
        if(!period.to().isAfter(period.from())) throw ApiProblem.invalid("SHIFT_TIME","Giờ kết thúc ca phải sau giờ bắt đầu.");
        var figures=sql.sql("""
            select coalesce(sum(tien_mat),0),coalesce(sum(chuyen_khoan),0),coalesce(sum(giam_gia),0),count(*)
            from hoa_don where thu_ngan=:cashier and trang_thai='DA_THANH_TOAN' and thoi_gian_tt>=:from and thoi_gian_tt<:to
            """).param("cashier",cashier).param("from",period.from()).param("to",period.to())
            .query((r,n)->new long[]{r.getLong(1),r.getLong(2),r.getLong(3),r.getLong(4)}).single();
        var canceled=sql.sql("""
            select ma_hoa_don from hoa_don where thu_ngan=:cashier and trang_thai='DA_HUY' and thoi_gian_tt>=:from and thoi_gian_tt<:to order by ma_hoa_don
            """).param("cashier",cashier).param("from",period.from()).param("to",period.to()).query(Long.class).list();
        var outstanding=sql.sql("select ma_ban from ban where trang_thai='CHO_THANH_TOAN' order by ma_ban").query(String.class).list();
        return new Summary(figures[0],figures[1],figures[2],figures[3],canceled,period.counted()-period.opening()-figures[0],outstanding);
    }

    private long cashier(Period input,Employee actor) {
        Long id=actor.role()==Role.THU_NGAN ? actor.id() : input.cashier();
        if(id==null || cashiers(actor).stream().noneMatch(c->c.id()==id)) throw ApiProblem.invalid("CASHIER","Chọn thu ngân của ca.");
        return id;
    }
}

@RestController @RequestMapping("/api/v1/shifts") @PreAuthorize("hasAnyRole('THU_NGAN','QUAN_LY')")
class ShiftsController {
    private final Shifts service;
    ShiftsController(Shifts service) { this.service=service; }
    @GetMapping("/cashiers") public List<Shifts.Cashier> cashiers(@AuthenticationPrincipal Employee actor) { return service.cashiers(actor); }
    @GetMapping public List<Shifts.Closed> history(@AuthenticationPrincipal Employee actor) { return service.history(actor); }
    @PostMapping("/preview") public Shifts.Summary preview(@Valid @RequestBody Shifts.Period input,@AuthenticationPrincipal Employee actor) { return service.preview(input,actor); }
    @PostMapping("/prepare") @PreAuthorize("hasRole('THU_NGAN')")
    public long prepare(@Valid @RequestBody Shifts.Period input,@AuthenticationPrincipal Employee actor) { return service.save(input,actor,false); }
    @PostMapping @PreAuthorize("hasRole('QUAN_LY')")
    public long close(@Valid @RequestBody Shifts.Period input,@AuthenticationPrincipal Employee actor) { return service.save(input,actor,true); }
}
