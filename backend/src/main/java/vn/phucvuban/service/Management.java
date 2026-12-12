package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceEvents.Topic.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.staff.Role;
import vn.phucvuban.web.ApiProblem;

@Service
class Management {
    record Category(@NotBlank @Pattern(regexp="[A-Z0-9]{1,12}") String id, @NotBlank @Size(max=100) String name,
                    @Min(0) int position, boolean selling) { }
    record Dish(@NotBlank @Pattern(regexp="[A-Z0-9]{1,12}") String id, @NotBlank String category,
                @NotBlank @Size(max=150) String name, @NotBlank @Size(max=30) String unit, @Min(1) @Max(999_999_999_999L) long price,
                @Size(max=255) String description, boolean selling, boolean soldOut) { }
    record Area(@NotBlank @Pattern(regexp="[A-Z0-9]{1,8}") String id, @NotBlank @Size(max=100) String name,
                @Size(max=255) String description) { }
    record Table(@NotBlank @Pattern(regexp="[A-Z0-9]{1,12}") String id, @NotBlank String area,
                 @Min(1) @Max(100) int seats, @Min(0) @Max(99) int x, @Min(0) @Max(99) int y,
                 boolean enabled, String state) { }
    record Staff(Long id, @NotBlank @Pattern(regexp="[a-z0-9_.-]{2,50}") String username,
                 @NotBlank @Size(max=100) String name, @NotNull Role role, @Size(max=20) String phone,
                 boolean enabled, @Size(max=72) String password) { }
    record Revenue(LocalDate day, long total, long cash, long transfer, long count) { }
    private final JdbcClient db;
    private final ServiceRepository store;
    private final Clock clock;
    private final ServiceEvents events;
    private final PasswordEncoder passwords;

    Management(JdbcClient db, ServiceRepository store, Clock clock, ServiceEvents events, PasswordEncoder passwords) {
        this.db=db; this.store=store; this.clock=clock; this.events=events; this.passwords=passwords;
    }

    public List<Category> categories() {
        return db.sql("select * from danh_muc order by thu_tu_hien_thi,ma_danh_muc")
            .query((r,n)->new Category(r.getString(1),r.getString(2),r.getInt(3),r.getBoolean(4))).list();
    }
    public List<Dish> dishes() {
        return db.sql("select * from mon_an order by ma_danh_muc,ma_mon").query((r,n)->new Dish(r.getString(1),r.getString(2),
            r.getString(3),r.getString(4),r.getLong(5),r.getString(6),r.getBoolean(7),r.getBoolean(8))).list();
    }
    public List<Area> areas() {
        return db.sql("select * from khu_vuc order by ma_khu_vuc").query((r,n)->new Area(r.getString(1),r.getString(2),r.getString(3))).list();
    }
    public List<Table> tables() {
        return db.sql("select ma_ban,ma_khu_vuc,so_cho,vi_tri_x,vi_tri_y,dang_su_dung,trang_thai from ban order by ma_khu_vuc,vi_tri_y,vi_tri_x")
            .query((r,n)->new Table(r.getString(1),r.getString(2),r.getInt(3),r.getInt(4),r.getInt(5),r.getBoolean(6),r.getString(7))).list();
    }
    public List<Staff> staff() {
        return db.sql("select ma_nhan_vien,ten_dang_nhap,ho_ten,ma_vai_tro,so_dien_thoai,trang_thai='HOAT_DONG' from nhan_vien order by ho_ten")
            .query((r,n)->new Staff(r.getLong(1),r.getString(2),r.getString(3),Role.valueOf(r.getString(4)),r.getString(5),r.getBoolean(6),null)).list();
    }

    @Transactional
    public void saveCategory(Category input, Employee actor) {
        db.sql("""
            insert into danh_muc values (:id,:name,:position,:selling) on conflict(ma_danh_muc) do update
            set ten_danh_muc=excluded.ten_danh_muc,thu_tu_hien_thi=excluded.thu_tu_hien_thi,dang_ban=excluded.dang_ban
            """).param("id",input.id()).param("name",input.name().strip()).param("position",input.position()).param("selling",input.selling()).update();
        audit(actor,"DANH_MUC",input.id());
    }
    @Transactional
    public void saveDish(Dish input, Employee actor) {
        db.sql("""
            insert into mon_an values (:id,:cat,:name,:unit,:price,:desc,:selling,false) on conflict(ma_mon) do update
            set ma_danh_muc=excluded.ma_danh_muc,ten_mon=excluded.ten_mon,don_vi_tinh=excluded.don_vi_tinh,
            don_gia=excluded.don_gia,mo_ta=excluded.mo_ta,dang_ban=excluded.dang_ban
            """).param("id",input.id()).param("cat",input.category()).param("name",input.name().strip()).param("unit",input.unit())
            .param("price",input.price()).param("desc",input.description()).param("selling",input.selling()).update();
        audit(actor,"MON_AN",input.id());
    }
    @Transactional
    public void saveArea(Area input, Employee actor) {
        db.sql("insert into khu_vuc values (:id,:name,:desc) on conflict(ma_khu_vuc) do update set ten_khu_vuc=excluded.ten_khu_vuc,mo_ta=excluded.mo_ta")
            .param("id",input.id()).param("name",input.name().strip()).param("desc",input.description()).update();
        audit(actor,"KHU_VUC",input.id());
    }
    @Transactional
    public void saveTable(Table input, Employee actor) {
        var occupied = db.sql("select trang_thai from ban where ma_ban=:id for update").param("id",input.id()).query(String.class).optional();
        if (occupied.isPresent()) {
            boolean activeBooking = db.sql("""
                select exists(select 1 from phieu_dat where ma_ban=:id and trang_thai='DA_XAC_NHAN'
                and (not :enabled or so_nguoi>:seats))
                """).param("id",input.id()).param("enabled",input.enabled()).param("seats",input.seats()).query(Boolean.class).single();
            if (activeBooking || !occupied.get().equals("TRONG") && !input.enabled()) {
                throw ApiProblem.conflict("TABLE_IN_USE", "Bàn có lượt phục vụ hoặc phiếu đặt cần xử lý trước.");
            }
        }
        db.sql("""
            insert into ban(ma_ban,ma_khu_vuc,so_cho,vi_tri_x,vi_tri_y,dang_su_dung) values (:id,:area,:seats,:x,:y,:enabled)
            on conflict(ma_ban) do update set ma_khu_vuc=excluded.ma_khu_vuc,so_cho=excluded.so_cho,
             vi_tri_x=excluded.vi_tri_x,vi_tri_y=excluded.vi_tri_y,dang_su_dung=excluded.dang_su_dung
            """).param("id",input.id()).param("area",input.area()).param("seats",input.seats()).param("x",input.x())
            .param("y",input.y()).param("enabled",input.enabled()).update();
        audit(actor,"BAN",input.id());
    }
    @Transactional
    public void saveStaff(Staff input, Employee actor) {
        String replacement = Reservations.blank(input.password());
        if (input.id() == null && replacement == null || replacement != null &&
            (replacement.length() < 8 || replacement.getBytes(StandardCharsets.UTF_8).length > 72)) {
            throw ApiProblem.invalid("PASSWORD_LENGTH", "Nhập mật khẩu từ 8 ký tự, tối đa 72 byte UTF-8.");
        }
        if (input.id() != null && input.id() == actor.id() && (!input.enabled() || input.role() != Role.QUAN_LY)) {
            throw ApiProblem.invalid("SELF_LOCK", "Dùng tài khoản quản lý khác để đổi quyền hoặc khóa tài khoản đang đăng nhập.");
        }
        String status = input.enabled() ? "HOAT_DONG" : "DA_KHOA";
        String change = input.id() == null ? """
            insert into nhan_vien(ten_dang_nhap,ho_ten,ma_vai_tro,so_dien_thoai,trang_thai,mat_khau_bam)
            values (:username,:name,:role,:phone,:status,:password) returning ma_nhan_vien
            """ : """
            update nhan_vien set ten_dang_nhap=:username,ho_ten=:name,ma_vai_tro=:role,so_dien_thoai=:phone,
              trang_thai=:status,mat_khau_bam=coalesce(:password,mat_khau_bam) where ma_nhan_vien=:id returning ma_nhan_vien
            """;
        var statement = db.sql(change).param("username",input.username()).param("name",input.name().strip())
            .param("role",input.role().name()).param("phone",input.phone()).param("status",status)
            .param("password",replacement == null ? null : passwords.encode(replacement));
        Long id = (input.id() == null ? statement : statement.param("id",input.id())).query(Long.class).optional()
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy nhân viên."));
        audit(actor,"NHAN_VIEN",id.toString());
    }

    public List<Revenue> revenue(LocalDate from, LocalDate to) {
        if (to.isBefore(from)) throw ApiProblem.invalid("DATES", "Ngày kết thúc phải bằng hoặc sau ngày bắt đầu.");
        return db.sql("""
            select (thoi_gian_tt at time zone 'Asia/Ho_Chi_Minh')::date as ngay,
              sum(tong_tien),sum(tien_mat),sum(chuyen_khoan),count(*) from hoa_don
            where trang_thai='DA_THANH_TOAN' and thoi_gian_tt>=:from and thoi_gian_tt<:length group by ngay order by ngay
            """).param("from",from.atStartOfDay(clock.getZone()).toOffsetDateTime())
            .param("length",to.plusDays(1).atStartOfDay(clock.getZone()).toOffsetDateTime())
            .query((r,n)->new Revenue(r.getObject(1,LocalDate.class),r.getLong(2),r.getLong(3),r.getLong(4),r.getLong(5))).list();
    }

    private void audit(Employee actor,String type,String id) {
        store.audit(actor.id(),clock.instant(),"CAP_NHAT_DANH_MUC",type,id);
        events.changed(FLOOR,KITCHEN,CHECKOUT);
    }
}

@RestController
@RequestMapping("/api/v1/management")
@PreAuthorize("hasRole('QUAN_LY')")
class ManagementController {
    private final Management service;
    ManagementController(Management service) { this.service=service; }
    @GetMapping("/categories") public List<Management.Category> categories() { return service.categories(); }
    @GetMapping("/dishes") public List<Management.Dish> dishes() { return service.dishes(); }
    @GetMapping("/areas") public List<Management.Area> areas() { return service.areas(); }
    @GetMapping("/tables") public List<Management.Table> tables() { return service.tables(); }
    @GetMapping("/staff") public List<Management.Staff> staff() { return service.staff(); }
    @GetMapping("/revenue") public List<Management.Revenue> revenue(@RequestParam LocalDate from,@RequestParam LocalDate to) { return service.revenue(from,to); }
    @PostMapping("/categories") public void category(@Valid @RequestBody Management.Category input,@AuthenticationPrincipal Employee actor) { service.saveCategory(input,actor); }
    @PostMapping("/dishes") public void dish(@Valid @RequestBody Management.Dish input,@AuthenticationPrincipal Employee actor) { service.saveDish(input,actor); }
    @PostMapping("/areas") public void area(@Valid @RequestBody Management.Area input,@AuthenticationPrincipal Employee actor) { service.saveArea(input,actor); }
    @PostMapping("/tables") public void table(@Valid @RequestBody Management.Table input,@AuthenticationPrincipal Employee actor) { service.saveTable(input,actor); }
    @PostMapping("/staff") public void staff(@Valid @RequestBody Management.Staff input,@AuthenticationPrincipal Employee actor) { service.saveStaff(input,actor); }
}
