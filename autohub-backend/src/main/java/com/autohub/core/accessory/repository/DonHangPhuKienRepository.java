package com.autohub.core.accessory.repository;

import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.enums.TrangThaiDonHang;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface DonHangPhuKienRepository extends JpaRepository<DonHangPhuKien, Long> {
    Optional<DonHangPhuKien> findByMaDonHang(String maDonHang);
    List<DonHangPhuKien> findByNguoiDungId(Long nguoiDungId);
    List<DonHangPhuKien> findByNguoiDungIdOrderByNgayDatDesc(Long nguoiDungId);
    List<DonHangPhuKien> findAllByOrderByNgayDatDesc();
    List<DonHangPhuKien> findAllByOrderByNgayDatDescIdDesc();
    List<DonHangPhuKien> findByTrangThai(TrangThaiDonHang trangThai);
    List<DonHangPhuKien> findByTrangThaiAndHanThanhToanBefore(TrangThaiDonHang trangThai, LocalDateTime time);
    List<DonHangPhuKien> findByTrangThaiInAndHanThanhToanBefore(List<TrangThaiDonHang> trangThais, LocalDateTime time);
    long countByTrangThai(TrangThaiDonHang trangThai);
    long countByTrangThaiIn(List<TrangThaiDonHang> trangThais);
    boolean existsByMaVanDonIgnoreCaseAndIdNot(String maVanDon, Long id);
    long countByVoucherId(Long voucherId);
}
