package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceData.TableState.*;
import static vn.phucvuban.service.ServiceEvents.Topic.FLOOR;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.web.ApiProblem;

@Service
class Reservations {
    record Booking(long id, String tableId, String name, String phone, OffsetDateTime arrival,
                   int guests, String area, String note, String state) { }
    record Form(@NotBlank @Size(max = 12) String tableId, @NotBlank @Size(max = 100) String name,
                @NotBlank @Pattern(regexp = "[+0-9][0-9 .-]{7,19}") String phone, @NotNull OffsetDateTime arrival,
                @Min(1) @Max(100) int guests, @Size(max = 8) String area, @Size(max = 255) String note) { }
    record Option(String id, String area, int seats, boolean available, String reason) { }
    record Reason(@NotBlank @Size(max = 255) String reason) { }
    private static final String COLUMNS = "ma_phieu, ma_ban, ten_khach, so_dien_thoai, ngay_gio_den, so_nguoi, khu_vuc_mong_muon, ghi_chu, trang_thai";
    private final JdbcClient sql;
    private final ServiceRepository store;
    private final ServiceEvents events;
    private final Clock clock;

    Reservations(JdbcClient sql, ServiceRepository store, ServiceEvents events, Clock clock) {
        this.sql = sql; this.store = store; this.events = events; this.clock = clock;
    }

    @Transactional(readOnly = true)
    List<Booking> day(LocalDate day) {
        return bookingRows(sql.sql("select " + COLUMNS + " from phieu_dat where ngay_gio_den >= :start and ngay_gio_den < :end order by ngay_gio_den, ma_ban")
            .param("start", day.atStartOfDay(clock.getZone()).toOffsetDateTime())
            .param("end", day.plusDays(1).atStartOfDay(clock.getZone()).toOffsetDateTime())).list();
    }

    @Transactional(readOnly = true)
    public List<Option> options(OffsetDateTime at, int guests, Long except) {
        return sql.sql("""
            select b.ma_ban, b.ma_khu_vuc, b.so_cho,
              case when b.so_cho < :guests then 'Không đủ chỗ'
              when exists (select 1 from phieu_dat p where p.ma_ban=b.ma_ban and p.ma_phieu <> :except
               and p.trang_thai in ('DA_XAC_NHAN','DA_CHECK_IN') and p.ngay_gio_den > :at - interval '2 hours'
               and p.ngay_gio_den < :at + interval '2 hours') then 'Trùng lịch dưới 2 giờ' end
            from ban b where b.dang_su_dung order by b.ma_khu_vuc,b.vi_tri_y,b.vi_tri_x
            """).param("guests", guests).param("except", except == null ? 0L : except).param("at", at)
            .query((rs, row) -> new Option(rs.getString(1), rs.getString(2), rs.getInt(3), rs.getString(4) == null, rs.getString(4))).list();
    }

    @Transactional
    public Booking save(Long id, Form input, Employee actor) {
        OffsetDateTime now = OffsetDateTime.now(clock);
        LocalTime arrivalTime = input.arrival().atZoneSameInstant(clock.getZone()).toLocalTime();
        if (input.arrival().isBefore(now) || arrivalTime.isBefore(LocalTime.of(10, 0)) || arrivalTime.isAfter(LocalTime.of(22, 30))) {
            throw ApiProblem.invalid("ARRIVAL_TIME", "Chọn giờ đến trong tương lai và trong giờ phục vụ 10:00–22:30.");
        }
        Booking before = id == null ? null : find(id);
        List<String> tables = before == null ? List.of(input.tableId()) :
            java.util.stream.Stream.of(before.tableId(), input.tableId()).distinct().sorted().toList();
        var locked = tables.stream().map(store::lockTable).toList();
        var target = locked.stream().filter(t -> t.id.equals(input.tableId())).findFirst().orElseThrow();
        if (before != null) {
            Booking current = find(id);
            if (!before.equals(current)) throw ApiProblem.conflict("BOOKING_CHANGED", "Phiếu vừa được cập nhật. Hãy tải lại.");
            requireConfirmed(current);
        }
        if (!target.enabled || options(input.arrival(), input.guests(), id).stream().noneMatch(o -> o.id().equals(target.id) && o.available())) {
            throw ApiProblem.conflict("BOOKING_CONFLICT", "Bàn thiếu chỗ hoặc có phiếu đặt cách giờ này dưới 2 giờ.");
        }
        String change = id == null ? """
            insert into phieu_dat(ma_ban,ten_khach,so_dien_thoai,ngay_gio_den,so_nguoi,khu_vuc_mong_muon,ghi_chu,trang_thai,nguoi_lap,thoi_gian_lap)
            values (:table,:name,:phone,:arrival,:guests,:area,:note,'DA_XAC_NHAN',:actor,:now) returning ma_phieu
            """ : """
            update phieu_dat set ma_ban=:table,ten_khach=:name,so_dien_thoai=:phone,ngay_gio_den=:arrival,
             so_nguoi=:guests,khu_vuc_mong_muon=:area,ghi_chu=:note where ma_phieu=:id returning ma_phieu
            """;
        var statement = sql.sql(change).param("table", target.id).param("name", input.name().strip()).param("phone", input.phone().strip())
            .param("arrival", input.arrival()).param("guests", input.guests()).param("area", blank(input.area())).param("note", blank(input.note()));
        long bookingId = (id == null ? statement.param("actor", actor.id()).param("now", now) : statement.param("id", id)).query(Long.class).single();
        for (var table : locked) if (Long.valueOf(bookingId).equals(table.heldBooking)) { table.heldBooking = null; table.state = TRONG; }
        if (target.state == TRONG && !input.arrival().isAfter(now.plusMinutes(30))) {
            target.state = DA_DAT;
            target.heldBooking = bookingId;
        }
        store.audit(actor.id(), clock.instant(), id == null ? "DAT_BAN" : "SUA_PHIEU_DAT", "PHIEU_DAT", Long.toString(bookingId));
        events.changed(FLOOR);
        return find(bookingId);
    }

    @Transactional
    public Booking transition(long id, boolean checkIn, String reason, Employee actor) {
        Booking first = find(id);
        var table = store.lockTable(first.tableId());
        Booking booking = find(id);
        if (!first.tableId().equals(booking.tableId())) throw ApiProblem.conflict("BOOKING_MOVED", "Phiếu đã đổi bàn. Hãy tải lại.");
        requireConfirmed(booking);
        if (checkIn && (!Long.valueOf(id).equals(table.heldBooking) || table.state != DA_DAT ||
            OffsetDateTime.now(clock).isAfter(booking.arrival().plusMinutes(15)))) {
            throw ApiProblem.conflict("CHECK_IN_UNAVAILABLE", "Phiếu chưa đến thời gian giữ bàn, đã quá hạn hoặc bàn chưa sẵn sàng.");
        }
        sql.sql("update phieu_dat set trang_thai=:state where ma_phieu=:id").param("id", id)
            .param("state", checkIn ? "DA_CHECK_IN" : "DA_HUY").update();
        if (!checkIn && Long.valueOf(id).equals(table.heldBooking)) { table.heldBooking = null; table.state = TRONG; }
        store.audit(actor.id(), clock.instant(), checkIn ? "CHECK_IN" : "HUY_PHIEU_DAT", "PHIEU_DAT", Long.toString(id), reason);
        events.changed(FLOOR);
        return find(id);
    }

    Booking readyToOpen(ServiceData.DiningTable table) {
        if (table.state == TRONG) return null;
        if (table.state == DA_DAT && table.heldBooking != null) {
            Booking booking = find(table.heldBooking);
            if (booking.state().equals("DA_CHECK_IN")) return booking;
        }
        throw ApiProblem.conflict("TABLE_UNAVAILABLE", "Chỉ mở bàn Trống hoặc bàn đã check-in.");
    }

    @Scheduled(fixedDelay = 15000)
    @Transactional
    public void synchronize() {
        OffsetDateTime now = OffsetDateTime.now(clock);
        List<String> tables = sql.sql("""
            select distinct b.ma_ban from ban b join phieu_dat p on p.ma_ban=b.ma_ban
            where b.dang_su_dung and p.trang_thai='DA_XAC_NHAN' and p.ngay_gio_den <= :limit order by b.ma_ban
            """).param("limit", now.plusMinutes(30)).query(String.class).list();
        boolean updated = false;
        for (String tableId : tables) {
            var table = store.lockTable(tableId);
            if (table.heldBooking != null) {
                Booking held = find(table.heldBooking);
                if (held.state().equals("DA_XAC_NHAN") && now.isAfter(held.arrival().plusMinutes(15))) {
                    table.heldBooking = null; table.state = TRONG; updated = true;
                }
            }
            updated |= sql.sql("update phieu_dat set trang_thai='KHONG_DEN' where ma_ban=:table and trang_thai='DA_XAC_NHAN' and ngay_gio_den < :cutoff")
                .param("table", tableId).param("cutoff", now.minusMinutes(15)).update() > 0;
            if (table.state != TRONG) continue;
            var next = sql.sql("select ma_phieu from phieu_dat where ma_ban=:table and trang_thai='DA_XAC_NHAN' and ngay_gio_den <= :limit order by ngay_gio_den limit 1")
                .param("table", tableId).param("limit", now.plusMinutes(30)).query(Long.class).optional();
            if (next.isPresent()) { table.state = DA_DAT; table.heldBooking = next.get(); updated = true; }
        }
        if (updated) events.changed(FLOOR);
    }

    private Booking find(long id) {
        return bookingRows(sql.sql("select " + COLUMNS + " from phieu_dat where ma_phieu=:id").param("id", id)).optional()
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy phiếu đặt bàn."));
    }

    private JdbcClient.MappedQuerySpec<Booking> bookingRows(JdbcClient.StatementSpec query) {
        return query.query((rs, row) -> new Booking(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
            rs.getObject(5, OffsetDateTime.class), rs.getInt(6), rs.getString(7), rs.getString(8), rs.getString(9)));
    }

    private static void requireConfirmed(Booking booking) {
        if (!booking.state().equals("DA_XAC_NHAN")) throw ApiProblem.conflict("BOOKING_FINAL", "Phiếu đã được xử lý.");
    }

    static String blank(String value) { return value == null || value.isBlank() ? null : value.strip(); }
}

@RestController
@RequestMapping("/api/v1/reservations")
@PreAuthorize("hasRole('LE_TAN')")
class ReservationsController {
    private final Reservations service;
    ReservationsController(Reservations service) { this.service = service; }

    @GetMapping public List<Reservations.Booking> day(@RequestParam LocalDate day) { return service.day(day); }
    @GetMapping("/options") public List<Reservations.Option> options(@RequestParam OffsetDateTime at, @RequestParam int guests,
        @RequestParam(required = false) Long except) { return service.options(at, guests, except); }
    @PostMapping public Reservations.Booking create(@RequestBody @Valid Reservations.Form input, @AuthenticationPrincipal Employee actor) {
        return service.save(null, input, actor);
    }
    @PostMapping("/{id}") public Reservations.Booking update(@PathVariable long id, @RequestBody @Valid Reservations.Form input,
        @AuthenticationPrincipal Employee actor) { return service.save(id, input, actor); }
    @PostMapping("/{id}/check-in") public Reservations.Booking arrive(@PathVariable long id, @AuthenticationPrincipal Employee actor) {
        return service.transition(id, true, null, actor);
    }
    @PostMapping("/{id}/cancel") public Reservations.Booking cancel(@PathVariable long id, @RequestBody @Valid Reservations.Reason input,
        @AuthenticationPrincipal Employee actor) { return service.transition(id, false, input.reason(), actor); }
}
