package com.autohub.core.showroom.entity;

import com.autohub.common.entity.BaseEntity;
import com.autohub.core.user.entity.NguoiDung;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "yeu_cau_doi_ca")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class YeuCauDoiCa extends BaseEntity {

    @Column(name = "ma_yeu_cau", nullable = false, unique = true, length = 30)
    private String maYeuCau;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "showroom_id", nullable = false)
    private Showroom showroom;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_yeu_cau_id", nullable = false)
    private NguoiDung nguoiYeuCau;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lich_truc_hien_tai_id")
    private LichTrucNhanVien lichTrucHienTai;

    @Column(name = "ngay_hien_tai", nullable = false)
    private LocalDate ngayHienTai;

    @Column(name = "ca_hien_tai", nullable = false, length = 30)
    @Builder.Default
    private String caHienTai = "CA_HANH_CHINH";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_doi_id", nullable = false)
    private NguoiDung nguoiDoi;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "lich_truc_doi_id")
    private LichTrucNhanVien lichTrucDoi;

    @Column(name = "ngay_doi", nullable = false)
    private LocalDate ngayDoi;

    @Column(name = "ca_doi", nullable = false, length = 30)
    @Builder.Default
    private String caDoi = "CA_HANH_CHINH";

    @Column(name = "ly_do", nullable = false, length = 500)
    private String lyDo;

    @Column(name = "trang_thai", nullable = false, length = 20)
    @Builder.Default
    private String trangThai = "PENDING"; // PENDING, APPROVED, REJECTED

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "nguoi_duyet_id")
    private NguoiDung nguoiDuyet;

    @Column(name = "ngay_duyet")
    private LocalDateTime ngayDuyet;

    @Column(name = "ngay_tao", nullable = false)
    @Builder.Default
    private LocalDateTime ngayTao = LocalDateTime.now();
}
