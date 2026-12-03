package com.autohub.core.showroom.repository;

import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.enums.TrangThaiXeDemo;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface XeDemoRepository extends JpaRepository<XeDemo, Long> {
    List<XeDemo> findByShowroomIdAndTrangThai(Long showroomId, TrangThaiXeDemo trangThai);
    List<XeDemo> findByTrangThaiAndDangHoatDongTrue(TrangThaiXeDemo trangThai);
    List<XeDemo> findByPhienBanXeId(Long phienBanXeId);
    long countByPhienBanXeIdAndTrangThaiAndDangHoatDongTrue(Long phienBanXeId, TrangThaiXeDemo trangThai);

    List<XeDemo> findAllByOrderByIdDesc();
    List<XeDemo> findByShowroomIdOrderByIdDesc(Long showroomId);
    java.util.Optional<XeDemo> findByBienSoIgnoreCase(String bienSo);
    long countByShowroomId(Long showroomId);
    long countByShowroomIdAndTrangThai(Long showroomId, TrangThaiXeDemo trangThai);
    long countByTrangThai(TrangThaiXeDemo trangThai);
    boolean existsByBienSoIgnoreCase(String bienSo);
    boolean existsByBienSoIgnoreCaseAndIdNot(String bienSo, Long id);
}
