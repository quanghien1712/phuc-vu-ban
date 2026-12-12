package vn.phucvuban.service;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

final class ServiceData {
    private ServiceData() { }

    enum TableState { TRONG, DA_DAT, CO_KHACH, CHO_THANH_TOAN, DANG_DON, DA_GOP }
    enum OrderState { DANG_MO, DA_THANH_TOAN, DA_GOP, BO_VE, DONG_KHONG_THU_TIEN }
    enum LineState {
        CHO, DANG_LAM, XONG, DA_PHUC_VU, DA_HUY, HET_MON, MIEN_PHI;

        boolean blocksPayment() { return this == CHO || this == DANG_LAM || this == XONG; }
    }
    enum InvoiceState { TAM_TINH, DA_THANH_TOAN, DA_HUY }

    @Entity(name = "DiningTable") @Table(name = "ban")
    static class DiningTable {
        @Id @Column(name = "ma_ban") String id;
        @Column(name = "ma_khu_vuc") String area;
        @Column(name = "so_cho") int seats;
        @Enumerated(EnumType.STRING) @Column(name = "trang_thai") TableState state;
        @Column(name = "ma_ban_chinh") String mainTable;
        @Column(name = "ma_phieu_giu") Long heldBooking;
        @Column(name = "dang_su_dung") boolean enabled;
    }

    @Entity(name = "MenuDish") @Table(name = "mon_an")
    static class MenuDish {
        @Id @Column(name = "ma_mon") String id;
        @Column(name = "ma_danh_muc") String category;
        @Column(name = "ten_mon") String name;
        @Column(name = "don_gia", precision = 12, scale = 0) BigDecimal unitPrice;
        @Column(name = "dang_ban") boolean selling;
        @Column(name = "het_mon") boolean soldOut;
    }

    @Entity(name = "MenuCategory") @Table(name = "danh_muc")
    static class MenuCategory {
        @Id @Column(name = "ma_danh_muc") String id;
        @Column(name = "dang_ban") boolean selling;
    }

    @Entity(name = "DiningOrder") @Table(name = "orders")
    static class DiningOrder {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "ma_order") Long id;
        @Column(name = "ma_ban") String tableId;
        @Column(name = "so_khach") int guests;
        @Column(name = "thoi_gian_mo") Instant openedAt;
        @Column(name = "thoi_gian_dong") Instant closedAt;
        @Enumerated(EnumType.STRING) @Column(name = "trang_thai") OrderState state;
        @Column(name = "nguoi_mo") long openedBy;
        @Column(name = "ma_phieu") Long bookingId;
        @Column(name = "ma_order_gop") Long mergedInto;
        @Column(name = "tien_that_thu", precision = 12, scale = 0) BigDecimal lost = BigDecimal.ZERO;
    }

    @Entity(name = "DishLine") @Table(name = "chi_tiet_order")
    static class DishLine {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "ma_chi_tiet") Long id;
        @Column(name = "ma_order") long orderId;
        @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "ma_mon") MenuDish dish;
        @Column(name = "so_luong") int quantity;
        @Column(name = "don_gia", precision = 12, scale = 0) BigDecimal unitPrice;
        @Column(name = "ghi_chu") String note;
        @Enumerated(EnumType.STRING) @Column(name = "trang_thai") LineState state;
        @Column(name = "nguoi_goi") long addedBy;
        @Column(name = "thoi_gian_goi") Instant addedAt;
        @Column(name = "nguoi_bat_dau") Long startedBy;
        @Column(name = "thoi_gian_bat_dau") Instant startedAt;
        @Column(name = "nguoi_hoan_tat") Long completedBy;
        @Column(name = "thoi_gian_hoan_tat") Instant completedAt;
        @Column(name = "nguoi_giao") Long deliveredBy;
        @Column(name = "thoi_gian_giao") Instant deliveredAt;
        @Column(name = "ly_do_huy") String cancellationReason;
        @Column(name = "ma_chi_tiet_cu") Long replaces;

        BigDecimal amount() { return unitPrice.multiply(BigDecimal.valueOf(quantity)); }
    }

    @Entity(name = "Invoice") @Table(name = "hoa_don")
    static class Invoice {
        @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "ma_hoa_don") Long id;
        @Column(name = "ma_order") long orderId;
        @Column(name = "tien_mon", precision = 12, scale = 0) BigDecimal subtotal;
        @Column(name = "phi_phuc_vu", precision = 12, scale = 0) BigDecimal serviceFee;
        @Column(name = "giam_gia", precision = 12, scale = 0) BigDecimal discount;
        @Column(name = "vat", precision = 12, scale = 0) BigDecimal vat;
        @Column(name = "tong_tien", precision = 12, scale = 0) BigDecimal total;
        @Column(name = "tien_mat", precision = 12, scale = 0) BigDecimal cash;
        @Column(name = "chuyen_khoan", precision = 12, scale = 0) BigDecimal transfer;
        @Column(name = "hinh_thuc_tt") String paymentMethod;
        @Enumerated(EnumType.STRING) @Column(name = "trang_thai") InvoiceState state;
        @Column(name = "thu_ngan") Long cashier;
        @Column(name = "thoi_gian_tt") Instant paidAt;
        @Column(name = "ma_hoa_don_goc") Long replaces;
        @Column(name = "ma_khuyen_mai") Long promotionId;
        @Column(name = "ma_voucher") String voucher;
        @Column(name = "ma_so_thue") String taxId;
        @Column(name = "ten_doanh_nghiep") String company;
        @Column(name = "dia_chi_doanh_nghiep") String address;
        @Column(name = "email_nhan") String email;
    }
}
