package com.autohub.core.showroom.entity;

import com.autohub.common.entity.BaseEntity;
import com.autohub.core.user.entity.NguoiDung;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "lich_truc_nhan_vien")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LichTrucNhanVien extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nhan_vien_id", nullable = false)
    private NguoiDung nhanVien;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "showroom_id", nullable = false)
    private Showroom showroom;

    @Column(name = "ngay_truc", nullable = false)
    private LocalDate ngayTruc;

    @Column(name = "ca_truc", nullable = false, length = 30)
    @Builder.Default
    private String caTruc = "CA_HANH_CHINH";

    @Column(name = "trang_thai", nullable = false, length = 30)
    @Builder.Default
    private String trangThai = "CHUA_NHAN_CA"; // CHUA_NHAN_CA, DANG_TRUC, HOAN_THANH, HOAN_THANH_TRE, VANG_MAT

    @Column(name = "gio_check_in")
    private LocalDateTime gioCheckIn;

    @Column(name = "gio_check_out")
    private LocalDateTime gioCheckOut;

    @Column(name = "so_phut_tre", nullable = false)
    @Builder.Default
    private Integer soPhutTre = 0;

    @Column(name = "ghi_chu_ket_ca", length = 500)
    private String ghiChuKetCa;

    @Column(name = "ghi_chu", length = 255)
    private String ghiChu;

    @Column(name = "ngay_tao")
    @Builder.Default
    private LocalDateTime ngayTao = LocalDateTime.now();
}
