package vn.phucvuban.service;

import static vn.phucvuban.service.ServiceData.*;
import static vn.phucvuban.service.ServiceViews.*;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vn.phucvuban.web.ApiProblem;

@Repository
class ServiceRepository {
    record Command(long actor, JsonNode input, JsonNode result) { }

    private final EntityManager entities;
    private final JdbcClient jdbc;
    private final ObjectMapper json;

    ServiceRepository(EntityManager entities, JdbcClient jdbc, ObjectMapper json) {
        this.entities = entities;
        this.jdbc = jdbc;
        this.json = json;
    }

    DiningTable lockTable(String id) {
        return Optional.ofNullable(entities.find(DiningTable.class, id, LockModeType.PESSIMISTIC_WRITE))
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy bàn."));
    }

    DiningTable table(String id) {
        return Optional.ofNullable(entities.find(DiningTable.class, id)).orElseThrow(() -> ApiProblem.missing("Không tìm thấy bàn."));
    }

    List<DiningTable> lockTableGroup(String mainId) {
        return entities.createQuery("from DiningTable t where t.id = :id or t.mainTable = :id order by t.id", DiningTable.class)
            .setParameter("id", mainId).setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    DiningOrder order(long id, boolean lock) {
        var order = lock ? entities.find(DiningOrder.class, id, LockModeType.PESSIMISTIC_WRITE) : entities.find(DiningOrder.class, id);
        return Optional.ofNullable(order).orElseThrow(() -> ApiProblem.missing("Không tìm thấy order."));
    }

    boolean hasOpenOrder(String tableId) {
        return !entities.createQuery("select o.id from DiningOrder o where o.tableId = :id and o.state = :state", Long.class)
            .setParameter("id", tableId).setParameter("state", OrderState.DANG_MO).setMaxResults(1).getResultList().isEmpty();
    }

    void persist(Object entity) { entities.persist(entity); }

    List<DishLine> lines(long orderId) {
        return entities.createQuery("from DishLine l join fetch l.dish where l.orderId = :id order by l.id", DishLine.class)
            .setParameter("id", orderId).getResultList();
    }

    DishLine line(long orderId, long lineId) {
        jdbc.sql("select ma_chi_tiet from chi_tiet_order where ma_chi_tiet=:line and ma_order=:order for update")
            .param("line", lineId).param("order", orderId).query(Long.class).optional();
        return entities.createQuery("from DishLine l join fetch l.dish where l.id = :line and l.orderId = :order", DishLine.class)
            .setParameter("line", lineId).setParameter("order", orderId).getResultList().stream().findFirst()
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy dòng món trong order."));
    }

    LineState currentLineState(long lineId) {
        return jdbc.sql("select trang_thai from chi_tiet_order where ma_chi_tiet=:id").param("id",lineId).query(String.class).optional()
            .map(LineState::valueOf).orElseThrow(() -> ApiProblem.missing("Không tìm thấy dòng món."));
    }

    List<MenuDish> availableCatalog(List<String> codes) {
        return entities.createQuery("""
            from MenuDish d where d.id in :codes and d.selling
            and exists (select 1 from MenuCategory c where c.id = d.category and c.selling)
            order by d.id
            """, MenuDish.class).setParameter("codes", codes).setLockMode(LockModeType.PESSIMISTIC_READ).getResultList();
    }

    List<FloorTable> floor(boolean checkoutOnly) {
        return jdbc.sql("""
            select b.ma_ban, k.ma_khu_vuc, k.ten_khu_vuc, b.so_cho, b.trang_thai, b.ma_ban_chinh,
                   o.ma_order, o.so_khach,
                   (select count(*) from chi_tiet_order d where d.ma_order = o.ma_order and d.trang_thai = 'XONG'),
                   coalesce(p.trang_thai = 'DA_CHECK_IN', false), p.so_nguoi, p.ngay_gio_den
            from ban b join khu_vuc k on k.ma_khu_vuc = b.ma_khu_vuc
            left join orders o on o.ma_ban = b.ma_ban and o.trang_thai = 'DANG_MO'
            left join phieu_dat p on p.ma_phieu = b.ma_phieu_giu
            where b.dang_su_dung and (not :checkout or b.trang_thai = 'CHO_THANH_TOAN')
            order by k.ma_khu_vuc, b.vi_tri_y, b.vi_tri_x, b.ma_ban
            """).param("checkout", checkoutOnly).query((rs, row) -> new FloorTable(rs.getString(1), rs.getString(2),
                rs.getString(3), rs.getInt(4), TableState.valueOf(rs.getString(5)), rs.getString(6),
                rs.getObject(7, Long.class), rs.getObject(8, Integer.class), rs.getInt(9), rs.getBoolean(10),
                rs.getObject(11, Integer.class), instant(rs.getObject(12, OffsetDateTime.class)))).list();
    }

    List<MenuItem> menu() {
        return jdbc.sql("""
            select m.ma_mon, d.ma_danh_muc, d.ten_danh_muc, m.ten_mon, m.don_vi_tinh, m.don_gia, not m.het_mon
            from mon_an m join danh_muc d on d.ma_danh_muc = m.ma_danh_muc
            where m.dang_ban and d.dang_ban order by d.thu_tu_hien_thi, m.ma_mon
            """).query((rs, row) -> new MenuItem(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getLong(6), rs.getBoolean(7))).list();
    }

    List<LineView> kitchen(boolean history) {
        return jdbc.sql("""
            select l.ma_chi_tiet, o.ma_order, o.ma_ban, m.ma_mon, m.ten_mon, l.so_luong, l.don_gia,
                   l.ghi_chu, l.trang_thai, l.thoi_gian_goi, l.thoi_gian_bat_dau, l.thoi_gian_hoan_tat, b.ma_khu_vuc,
                   exists(select 1 from yeu_cau_duyet q where q.ma_chi_tiet=l.ma_chi_tiet and q.loai='HUY_MON' and q.trang_thai='CHO_DUYET')
            from chi_tiet_order l join orders o on o.ma_order = l.ma_order join mon_an m on m.ma_mon = l.ma_mon join ban b on b.ma_ban=o.ma_ban
            where (not :history and o.trang_thai = 'DANG_MO' and l.trang_thai in ('CHO', 'DANG_LAM', 'XONG'))
               or (:history and l.trang_thai in ('DA_HUY','HET_MON','MIEN_PHI'))
            order by case when :history then l.thoi_gian_goi end desc, l.thoi_gian_goi, l.ma_chi_tiet
            limit :limit
            """).param("history",history).param("limit",history?150:Integer.MAX_VALUE)
            .query((rs, row) -> new LineView(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4),
                rs.getString(5), rs.getInt(6), rs.getLong(7), rs.getString(8), LineState.valueOf(rs.getString(9)),
                rs.getObject(10, OffsetDateTime.class).toInstant(), instant(rs.getObject(11, OffsetDateTime.class)),
                instant(rs.getObject(12, OffsetDateTime.class)), null,rs.getString(13),rs.getBoolean(14))).list();
    }

    boolean hasReplacement(long line) {
        return jdbc.sql("select exists(select 1 from chi_tiet_order where ma_chi_tiet_cu=:line and trang_thai not in ('DA_HUY','HET_MON'))")
            .param("line",line).query(Boolean.class).single();
    }

    void linkReplacement(long original,long replacement) {
        jdbc.sql("""
            update tac_vu_dong_mon set ma_dong_thay_the=:replacement where ma_tac_vu=(
                select ma_tac_vu from tac_vu_dong_mon where ma_chi_tiet=:original and jsonb_exists(noi_dung,'input') limit 1)
            """)
            .param("replacement",replacement).param("original",original).update();
    }

    boolean pendingDiscount(long invoice) {
        return jdbc.sql("select exists(select 1 from yeu_cau_duyet where ma_hoa_don=:id and loai='GIAM_GIA' and trang_thai='CHO_DUYET')")
            .param("id",invoice).query(Boolean.class).single();
    }

    Optional<Command> batch(long order, UUID id) {
        return jdbc.sql("select nguoi_gui, noi_dung_gui, ket_qua from luot_gui_bep where ma_order = :order and ma_gui = :id")
            .param("order", order).param("id", id)
            .query((rs, row) -> new Command(rs.getLong(1), tree(rs.getString(2)), tree(rs.getString(3)))).optional();
    }

    List<KitchenSlip> kitchenSlips(long order,long actor) {
        return jdbc.sql("""
            select ma_gui,ket_qua from luot_gui_bep where ma_order=:order and nguoi_gui=:actor
             and jsonb_array_length(ket_qua->'lines')>0 order by ma_gui limit 100
            """).param("order",order).param("actor",actor).query((rs, row) -> new KitchenSlip(rs.getObject(1,UUID.class),
                json.convertValue(tree(rs.getString(2)),BatchResult.class))).list();
    }

    void saveBatch(long order, UUID id, long actor, JsonNode input, Object result) {
        jdbc.sql("""
            insert into luot_gui_bep (ma_order, ma_gui, nguoi_gui, noi_dung_gui, ket_qua)
            values (:order, :id, :actor, cast(:input as jsonb), cast(:result as jsonb))
            """).param("order", order).param("id", id).param("actor", actor).param("input", input.toString())
            .param("result", json.valueToTree(result).toString()).update();
    }

    Optional<Command> action(UUID id) {
        return jdbc.sql("select nguoi_gui, noi_dung, ket_qua from tac_vu_dong_mon where ma_tac_vu = :id")
            .param("id", id).query((rs, row) -> new Command(rs.getLong(1), tree(rs.getString(2)), tree(rs.getString(3)))).optional();
    }

    void saveAction(long order, long line, UUID id, long actor, JsonNode input, Object result) {
        jdbc.sql("""
            insert into tac_vu_dong_mon (ma_order, ma_chi_tiet, ma_tac_vu, nguoi_gui, noi_dung, ket_qua)
            values (:order, :line, :id, :actor, cast(:input as jsonb), cast(:result as jsonb))
            """).param("order", order).param("line", line).param("id", id).param("actor", actor).param("input", input.toString())
            .param("result", json.valueToTree(result).toString()).update();
    }

    Optional<Invoice> liveInvoice(long orderId) {
        return entities.createQuery("from Invoice i where i.orderId = :id and i.state in :states", Invoice.class)
            .setParameter("id", orderId).setParameter("states", List.of(InvoiceState.TAM_TINH, InvoiceState.DA_THANH_TOAN))
            .getResultList().stream().findFirst();
    }

    Invoice invoice(long id) {
        return Optional.ofNullable(entities.find(Invoice.class, id))
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy hóa đơn."));
    }

    long invoiceOrderId(long id) {
        return jdbc.sql("select ma_order from hoa_don where ma_hoa_don = :id").param("id", id).query(Long.class).optional()
            .orElseThrow(() -> ApiProblem.missing("Không tìm thấy hóa đơn."));
    }

    void replaceBillLines(long id, List<BillLine> lines) {
        jdbc.sql("delete from chi_tiet_hoa_don where ma_hoa_don = :id").param("id", id).update();
        for (BillLine line : lines) {
            jdbc.sql("insert into chi_tiet_hoa_don values (:bill, :line, :quantity, :amount)")
                .param("bill", id).param("line", line.lineId()).param("quantity", line.quantity()).param("amount", line.amount()).update();
        }
    }

    List<BillLine> billLines(long id) {
        return jdbc.sql("""
            select l.ma_chi_tiet, m.ten_mon, d.so_luong, l.don_gia, d.thanh_tien
            from chi_tiet_hoa_don d join chi_tiet_order l on l.ma_chi_tiet = d.ma_chi_tiet
            join mon_an m on m.ma_mon = l.ma_mon where d.ma_hoa_don = :id order by l.ma_chi_tiet
            """).param("id", id).query((rs, row) -> new BillLine(rs.getLong(1), rs.getString(2), rs.getInt(3),
                rs.getLong(4), rs.getLong(5))).list();
    }

    List<BillSummary> paidBills() {
        return jdbc.sql("""
            select h.ma_hoa_don, o.ma_ban, h.tong_tien, h.thoi_gian_tt, h.trang_thai from hoa_don h join orders o on o.ma_order = h.ma_order
            where h.thoi_gian_tt is not null order by h.thoi_gian_tt desc, h.ma_hoa_don desc limit 100
            """).query((rs, row) -> new BillSummary(rs.getLong(1), rs.getString(2), rs.getLong(3),
                rs.getObject(4, OffsetDateTime.class).toInstant(), InvoiceState.valueOf(rs.getString(5)))).list();
    }

    Optional<Invoice> replacement(long id) {
        return entities.createQuery("from Invoice i where i.replaces=:id", Invoice.class).setParameter("id",id).getResultList().stream().findFirst();
    }

    String employeeName(long id) {
        return jdbc.sql("select ho_ten from nhan_vien where ma_nhan_vien = :id").param("id", id).query(String.class).single();
    }

    void audit(long actor, Instant now, String operation, String object, String id) {
        audit(actor, now, operation, object, id, null);
    }

    void audit(long actor, Instant now, String operation, String object, String id, String reason) {
        jdbc.sql("""
            insert into nhat_ky_kiem_toan (nguoi_thuc_hien, thoi_diem, thao_tac, loai_doi_tuong, ma_doi_tuong, ly_do)
            values (:actor, :now, :operation, :object, :id, :reason)
            """).param("actor", actor).param("now", now.atOffset(ZoneOffset.UTC)).param("operation", operation)
            .param("object", object).param("id", id).param("reason", reason).update();
    }

    private JsonNode tree(String data) {
        try { return json.readTree(data); }
        catch (JsonProcessingException invalid) { throw new IllegalStateException("Invalid JSON in database", invalid); }
    }

    private static Instant instant(OffsetDateTime time) { return time == null ? null : time.toInstant(); }
}
