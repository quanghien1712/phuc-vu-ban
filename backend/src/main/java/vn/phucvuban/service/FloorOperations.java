package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceData.*;
import static vn.phucvuban.service.ServiceEvents.Topic.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Clock;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import vn.phucvuban.staff.Employee;
import vn.phucvuban.web.ApiProblem;

@Service
class FloorOperations {
    record Move(@NotBlank @Size(max = 12) String tableId) { }
    record Merge(@NotEmpty @Size(max = 20) List<@NotNull @Positive Long> orders) { }
    record Stock(String id, String name, String area, boolean soldOut) { }
    private final ServiceRepository store;
    private final JdbcClient sql;
    private final Clock clock;
    private final ServiceEvents events;

    FloorOperations(ServiceRepository store, JdbcClient sql, Clock clock, ServiceEvents events) {
        this.store = store; this.sql = sql; this.clock = clock; this.events = events;
    }

    @Transactional
    public void move(long id, Move input, Employee actor) {
        var order = store.order(id, true);
        List<DiningTable> tables = java.util.stream.Stream.of(order.tableId, input.tableId()).distinct().sorted().map(store::lockTable).toList();
        var source = tables.stream().filter(t -> t.id.equals(order.tableId)).findFirst().orElseThrow();
        var target = tables.stream().filter(t -> t.id.equals(input.tableId())).findFirst().orElseThrow();
        occupied(order, source);
        if (hasChildren(source.id)) throw ApiProblem.conflict("GROUPED_TABLE", "Bàn chính đang gộp chỉ có thể gộp thêm bàn.");
        if (!target.enabled || target.state != TableState.TRONG || target.seats < order.guests) {
            throw ApiProblem.conflict("DESTINATION_UNAVAILABLE", "Chọn bàn Trống và đủ chỗ cho cả nhóm.");
        }
        order.tableId = target.id;
        target.state = TableState.CO_KHACH;
        source.state = TableState.DANG_DON;
        store.audit(actor.id(), clock.instant(), "CHUYEN_BAN", "ORDER", Long.toString(id), source.id + " → " + target.id);
        events.changed(FLOOR, KITCHEN, CHECKOUT);
    }

    @Transactional
    public void merge(long id, Merge input, Employee actor) {
        TreeSet<Long> ids = new TreeSet<>(input.orders());
        if (!ids.add(id) || ids.size() != input.orders().size() + 1) throw ApiProblem.invalid("MERGE_SELECTION", "Chọn các order phụ khác nhau.");
        List<DiningOrder> orders = ids.stream().map(key -> store.order(key, true)).toList();
        Map<String, DiningTable> tables = new HashMap<>();
        orders.stream().map(o -> o.tableId).distinct().sorted().forEach(key -> tables.put(key, store.lockTable(key)));
        DiningOrder main = orders.stream().filter(o -> o.id.equals(id)).findFirst().orElseThrow();
        var now = clock.instant();
        for (var order : orders) {
            var table = tables.get(order.tableId);
            occupied(order, table);
            if (order.id.equals(id)) continue;
            if (hasChildren(table.id)) throw ApiProblem.conflict("GROUPED_TABLE", "Không chọn bàn " + table.id + " vì đây là bàn chính của nhóm khác.");
            sql.sql("update chi_tiet_order set ma_order=:main where ma_order=:other").param("main", id).param("other", order.id).update();
            main.guests += order.guests;
            order.state = OrderState.DA_GOP; order.closedAt = now; order.mergedInto = id;
            table.state = TableState.DA_GOP; table.mainTable = main.tableId;
        }
        store.audit(actor.id(), now, "GOP_BAN", "ORDER", Long.toString(id), input.orders().toString());
        events.changed(FLOOR, KITCHEN, CHECKOUT);
    }

    @Transactional(readOnly = true)
    public List<Stock> stock() {
        return sql.sql("select m.ma_mon,m.ten_mon,c.ten_danh_muc,m.het_mon from mon_an m join danh_muc c using(ma_danh_muc) where m.dang_ban and c.dang_ban order by c.thu_tu_hien_thi,m.ma_mon")
            .query((rs, row) -> new Stock(rs.getString(1),rs.getString(2),rs.getString(3),rs.getBoolean(4))).list();
    }

    @Transactional
    public void stock(String id, boolean soldOut, String reason, Employee actor) {
        if(soldOut && Reservations.blank(reason)==null) throw ApiProblem.invalid("STOCK_REASON","Nhập lý do báo hết món.");
        int count = sql.sql("update mon_an set het_mon=:sold where ma_mon=:id and dang_ban").param("sold", soldOut).param("id", id).update();
        if (count == 0) throw ApiProblem.missing("Không tìm thấy món đang bán.");
        if (soldOut) sql.sql("""
            update chi_tiet_order l set trang_thai='HET_MON' from orders o
            where l.ma_order=o.ma_order and o.trang_thai='DANG_MO' and l.ma_mon=:id and l.trang_thai='CHO'
            """).param("id", id).update();
        store.audit(actor.id(), clock.instant(), soldOut ? "BAO_HET_MON" : "MO_LAI_MON", "MON_AN", id,Reservations.blank(reason));
        events.changed(FLOOR, KITCHEN);
    }

    private boolean hasChildren(String table) {
        return sql.sql("select exists(select 1 from ban where ma_ban_chinh=:id)").param("id",table).query(Boolean.class).single();
    }

    private static void occupied(DiningOrder order, DiningTable table) {
        OrderService.requireOpen(order);
        if (table.state != TableState.CO_KHACH) throw ApiProblem.conflict("TABLE_CHANGED", "Bàn " + table.id + " phải đang Có khách.");
    }
}

@RestController
@RequestMapping("/api/v1")
class FloorOperationsController {
    record StockChange(boolean soldOut,@Size(max=255) String reason) { }
    private final FloorOperations service;
    FloorOperationsController(FloorOperations service) { this.service=service; }

    @PostMapping("/orders/{id}/move") @PreAuthorize("hasRole('PHUC_VU')")
    public void move(@PathVariable long id, @Valid @RequestBody FloorOperations.Move input, @AuthenticationPrincipal Employee actor) {
        service.move(id, input, actor);
    }
    @PostMapping("/orders/{id}/merge") @PreAuthorize("hasRole('PHUC_VU')")
    public void merge(@PathVariable long id, @Valid @RequestBody FloorOperations.Merge input, @AuthenticationPrincipal Employee actor) {
        service.merge(id, input, actor);
    }
    @GetMapping("/stock") @PreAuthorize("hasRole('BEP')")
    public List<FloorOperations.Stock> stock() { return service.stock(); }
    @PostMapping("/stock/{id}") @PreAuthorize("hasRole('BEP')")
    public void stock(@PathVariable String id, @Valid @RequestBody StockChange input, @AuthenticationPrincipal Employee actor) {
        service.stock(id, input.soldOut(),input.reason(), actor);
    }
}
