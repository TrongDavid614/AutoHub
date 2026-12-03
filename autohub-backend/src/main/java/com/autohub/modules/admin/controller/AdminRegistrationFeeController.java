package com.autohub.modules.admin.controller;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.dto.PageResponseDto;
import com.autohub.core.pricing.entity.BieuPhiLanBanh;
import com.autohub.core.pricing.entity.TinhThanh;
import com.autohub.core.pricing.repository.BieuPhiLanBanhRepository;
import com.autohub.core.pricing.repository.TinhThanhRepository;
import com.autohub.modules.admin.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping({"/admin/registration-fees", "/admin/fees"})
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminRegistrationFeeController {

    private final BieuPhiLanBanhRepository bieuPhiLanBanhRepository;
    private final TinhThanhRepository tinhThanhRepository;

    // ==========================================
    // 1. BIỂU PHÍ LĂN BÁNH & TRƯỚC BẠ THEO TỈNH
    // ==========================================

    @GetMapping
    public ResponseEntity<ApiResponse<PageResponseDto<AdminRegistrationFeeDto>>> getAllRegistrationFees(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        List<BieuPhiLanBanh> list = bieuPhiLanBanhRepository.findAllByOrderByIdAsc();
        if (keyword != null && !keyword.trim().isEmpty()) {
            String q = keyword.trim().toLowerCase();
            list = list.stream()
                    .filter(f -> f.getTinhThanh() != null && f.getTinhThanh().getTenTinh() != null
                            && f.getTinhThanh().getTenTinh().toLowerCase().contains(q))
                    .collect(Collectors.toList());
        }
        List<AdminRegistrationFeeDto> dtos = list.stream()
                .map(this::toFeeDto)
                .collect(Collectors.toList());

        PageResponseDto<AdminRegistrationFeeDto> pagedData = PageResponseDto.of(dtos, page, size);
        return ResponseEntity.ok(ApiResponse.ok(pagedData, "Tải biểu phí lăn bánh theo tỉnh thành thành công"));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<AdminRegistrationFeeDto>> createRegistrationFee(
            @Valid @RequestBody CreateRegistrationFeeRequest request) {

        TinhThanh tinhThanh = tinhThanhRepository.findById(request.getProvinceId())
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy tỉnh/thành phố với ID: " + request.getProvinceId()));

        if (bieuPhiLanBanhRepository.existsByTinhThanhId(request.getProvinceId())) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Biểu phí cho tỉnh/thành '" + tinhThanh.getTenTinh() + "' đã tồn tại"));
        }

        BieuPhiLanBanh fee = BieuPhiLanBanh.builder()
                .tinhThanh(tinhThanh)
                .tyLePhiTruocBa(request.getRegistrationTaxRate())
                .phiCapBienSo(request.getLicensePlateFee())
                .phiDangKiem(request.getInspectionFee() != null ? request.getInspectionFee() : BigDecimal.valueOf(90000))
                .phiBaoTriDuongBo(request.getRoadMaintenanceFee() != null ? request.getRoadMaintenanceFee() : BigDecimal.valueOf(1560000))
                .phiBaoHiemTNDS(request.getMandatoryInsuranceFee() != null ? request.getMandatoryInsuranceFee() : BigDecimal.valueOf(480700))
                .ngayApDung(request.getEffectiveDate() != null ? request.getEffectiveDate() : LocalDate.now())
                .ngayHetHieuLuc(request.getExpiryDate())
                .build();

        fee = bieuPhiLanBanhRepository.save(fee);
        log.info("Admin created new registration fee for province: {}", tinhThanh.getTenTinh());

        return ResponseEntity.ok(ApiResponse.ok(toFeeDto(fee), "Thêm biểu phí lăn bánh mới thành công"));
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<ApiResponse<AdminRegistrationFeeDto>> updateRegistrationFee(
            @PathVariable Long id,
            @Valid @RequestBody UpdateRegistrationFeeRequest request) {

        BieuPhiLanBanh fee = bieuPhiLanBanhRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy biểu phí với ID: " + id));

        if (request.getRegistrationTaxRate() != null) fee.setTyLePhiTruocBa(request.getRegistrationTaxRate());
        if (request.getLicensePlateFee() != null) fee.setPhiCapBienSo(request.getLicensePlateFee());
        if (request.getInspectionFee() != null) fee.setPhiDangKiem(request.getInspectionFee());
        if (request.getRoadMaintenanceFee() != null) fee.setPhiBaoTriDuongBo(request.getRoadMaintenanceFee());
        if (request.getMandatoryInsuranceFee() != null) fee.setPhiBaoHiemTNDS(request.getMandatoryInsuranceFee());
        if (request.getEffectiveDate() != null) fee.setNgayApDung(request.getEffectiveDate());
        if (request.getExpiryDate() != null) fee.setNgayHetHieuLuc(request.getExpiryDate());

        fee = bieuPhiLanBanhRepository.save(fee);
        log.info("Admin updated registration fee #{}", id);

        return ResponseEntity.ok(ApiResponse.ok(toFeeDto(fee), "Cập nhật biểu phí lăn bánh thành công"));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> deleteRegistrationFee(@PathVariable Long id) {
        BieuPhiLanBanh fee = bieuPhiLanBanhRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy biểu phí với ID: " + id));

        bieuPhiLanBanhRepository.delete(fee);
        log.info("Admin deleted registration fee #{}", id);

        return ResponseEntity.ok(ApiResponse.ok(null, "Xóa biểu phí thành công"));
    }

    // ==========================================
    // 2. THỐNG KÊ TỔNG QUAN
    // ==========================================

    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<FeeStatsDto>> getFeeStats() {
        int totalProvinces = (int) tinhThanhRepository.count();
        List<BieuPhiLanBanh> fees = bieuPhiLanBanhRepository.findAll();
        int configuredProvinces = fees.size();

        double avgTax = fees.stream()
                .filter(f -> f.getTyLePhiTruocBa() != null)
                .mapToDouble(BieuPhiLanBanh::getTyLePhiTruocBa)
                .average()
                .orElse(10.0);

        BigDecimal kv1PlateFee = fees.stream()
                .filter(f -> f.getTinhThanh() != null
                        && f.getTinhThanh().getPhanVungBienSo() != null
                        && f.getTinhThanh().getPhanVungBienSo().contains("1")
                        && f.getPhiCapBienSo() != null)
                .map(BieuPhiLanBanh::getPhiCapBienSo)
                .findFirst()
                .orElse(BigDecimal.valueOf(20000000));

        BigDecimal kv2PlateFee = fees.stream()
                .filter(f -> f.getTinhThanh() != null
                        && (f.getTinhThanh().getPhanVungBienSo() == null
                        || !f.getTinhThanh().getPhanVungBienSo().contains("1"))
                        && f.getPhiCapBienSo() != null)
                .map(BieuPhiLanBanh::getPhiCapBienSo)
                .findFirst()
                .orElse(BigDecimal.valueOf(1000000));

        List<Long> configuredProvinceIds = fees.stream()
                .filter(f -> f.getTinhThanh() != null && f.getTinhThanh().getId() != null)
                .map(f -> f.getTinhThanh().getId())
                .distinct()
                .toList();

        FeeStatsDto stats = FeeStatsDto.builder()
                .totalProvinces(totalProvinces)
                .configuredProvinces(configuredProvinces)
                .avgRegistrationTaxRate(Math.round(avgTax * 10.0) / 10.0)
                .evTaxRate(0.0)
                .kv1LicensePlateFee(kv1PlateFee)
                .kv2LicensePlateFee(kv2PlateFee)
                .configuredProvinceIds(configuredProvinceIds)
                .build();

        return ResponseEntity.ok(ApiResponse.ok(stats, "Tải thống kê biểu phí lăn bánh thành công"));
    }

    // ==========================================
    // MAPPERS
    // ==========================================

    private AdminRegistrationFeeDto toFeeDto(BieuPhiLanBanh b) {
        TinhThanh tt = b.getTinhThanh();
        LocalDate now = LocalDate.now();
        boolean isActive = b.getNgayHetHieuLuc() == null || !b.getNgayHetHieuLuc().isBefore(now);

        return AdminRegistrationFeeDto.builder()
                .id(b.getId())
                .provinceId(tt != null ? tt.getId() : null)
                .provinceName(tt != null ? tt.getTenTinh() : "Toàn quốc")
                .region(resolveRegion(tt))
                .licensePlateZone(tt != null ? tt.getPhanVungBienSo() : "Vùng 2")
                .registrationTaxRate(b.getTyLePhiTruocBa() != null ? b.getTyLePhiTruocBa() : 10.0)
                .electricTaxRate(0.0)
                .licensePlateFee(b.getPhiCapBienSo() != null ? b.getPhiCapBienSo() : BigDecimal.valueOf(1000000))
                .inspectionFee(b.getPhiDangKiem() != null ? b.getPhiDangKiem() : BigDecimal.valueOf(340000))
                .roadMaintenanceFee(b.getPhiBaoTriDuongBo() != null ? b.getPhiBaoTriDuongBo() : BigDecimal.valueOf(1560000))
                .mandatoryInsuranceFee(b.getPhiBaoHiemTNDS() != null ? b.getPhiBaoHiemTNDS() : BigDecimal.valueOf(873400))
                .effectiveDate(b.getNgayApDung())
                .expiryDate(b.getNgayHetHieuLuc())
                .active(isActive)
                .build();
    }

    private String resolveRegion(TinhThanh tinhThanh) {
        if (tinhThanh == null || tinhThanh.getTenTinh() == null) return "Toàn quốc";
        String name = tinhThanh.getTenTinh().toLowerCase();

        if (name.contains("hà nội") || name.contains("quảng ninh") || name.contains("hải phòng") ||
                name.contains("hưng yên") || name.contains("hải dương") || name.contains("bắc ninh") ||
                name.contains("vĩnh phúc") || name.contains("thái nguyên") || name.contains("nam định") ||
                name.contains("ninh bình") || name.contains("thái bình") || name.contains("hà nam") ||
                name.contains("bắc giang") || name.contains("phú thọ") || name.contains("lạng sơn") ||
                name.contains("hòa bình")) {
            return "Miền Bắc";
        }

        if (name.contains("đà nẵng") || name.contains("huế") || name.contains("quảng nam") ||
                name.contains("quảng ngãi") || name.contains("bình định") || name.contains("khánh hòa") ||
                name.contains("nghệ an") || name.contains("hà tĩnh") || name.contains("thanh hóa") ||
                name.contains("lâm đồng")) {
            return "Miền Trung";
        }

        return "Miền Nam";
    }
}
