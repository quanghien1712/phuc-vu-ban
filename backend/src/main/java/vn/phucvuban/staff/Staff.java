package vn.phucvuban.staff;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "nhan_vien")
class Staff {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) @Column(name = "ma_nhan_vien")
    Long id;
    @Column(name = "ten_dang_nhap")
    String username;
    @Column(name = "ho_ten")
    String name;
    @Enumerated(EnumType.STRING) @Column(name = "ma_vai_tro")
    Role role;
    @Column(name = "mat_khau_bam")
    String hash;
    @Column(name = "trang_thai")
    String status;
    @Column(name = "so_lan_sai")
    int failed;
    @Column(name = "khoa_den")
    Instant lockedUntil;

    Employee employee() {
        return new Employee(id, username, name, role);
    }
}
