package com.autohub.core.showroom.repository;

import com.autohub.core.showroom.entity.YeuCauDoiCa;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface YeuCauDoiCaRepository extends JpaRepository<YeuCauDoiCa, Long> {

    List<YeuCauDoiCa> findAllByOrderByNgayTaoDesc();

    List<YeuCauDoiCa> findByShowroomIdOrderByNgayTaoDesc(Long showroomId);

    List<YeuCauDoiCa> findByNguoiYeuCauIdOrNguoiDoiIdOrderByNgayTaoDesc(Long nguoiYeuCauId, Long nguoiDoiId);

    Optional<YeuCauDoiCa> findByMaYeuCau(String maYeuCau);

    boolean existsByLichTrucHienTaiIdAndTrangThai(Long lichTrucHienTaiId, String trangThai);

    boolean existsByLichTrucDoiIdAndTrangThai(Long lichTrucDoiId, String trangThai);

    long countByTrangThai(String trangThai);

    long countByShowroomIdAndTrangThai(Long showroomId, String trangThai);

    List<YeuCauDoiCa> findByLichTrucHienTaiIdOrLichTrucDoiId(Long lichTrucHienTaiId, Long lichTrucDoiId);
}
