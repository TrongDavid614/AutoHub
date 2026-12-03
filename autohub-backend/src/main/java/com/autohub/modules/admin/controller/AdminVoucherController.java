package com.autohub.modules.admin.controller;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.dto.PageResponseDto;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.pricing.entity.Voucher;
import com.autohub.core.pricing.repository.VoucherRepository;
import com.autohub.modules.admin.dto.AdminVoucherDto;
import com.autohub.modules.admin.dto.CreateVoucherRequest;
import com.autohub.modules.admin.dto.UpdateVoucherRequest;
import com.autohub.modules.admin.dto.VoucherStatsDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/admin/vouchers")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
public class AdminVoucherController {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final VoucherRepository voucherRepository;
    private final DonHangPhuKienRepository donHangPhuKienRepository;

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<PageResponseDto<AdminVoucherDto>>> getAllVouchers(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false, defaultValue = "ALL") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        LocalDate today = LocalDate.now(VN_ZONE);
        String normalizedStatus = status != null ? status.trim().toUpperCase() : "ALL";

        List<Voucher> list = voucherRepository.findAllByOrderByIdDesc();
        if (keyword != null && !keyword.trim().isEmpty()) {
            String q = keyword.trim().toUpperCase();
            list = list.stream()
                    .filter(v -> v.getMaVoucher() != null && v.getMaVoucher().toUpperCase().contains(q))
                    .collect(Collectors.toList());
        }
        if (!"ALL".equals(normalizedStatus)) {
            list = list.stream()
                    .filter(v -> normalizedStatus.equals(resolveStatusCategory(v, today)))
                    .collect(Collectors.toList());
        }

        List<AdminVoucherDto> dtos = list.stream()
                .map(v -> toDto(v, today))
                .collect(Collectors.toList());

        PageResponseDto<AdminVoucherDto> pagedData = PageResponseDto.of(dtos, page, size);
        return ResponseEntity.ok(ApiResponse.ok(pagedData, "Tải danh sách voucher khuyến mãi thành công"));
    }

    @GetMapping("/stats")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<VoucherStatsDto>> getVoucherStats() {
        LocalDate today = LocalDate.now(VN_ZONE);
        List<Voucher> all = voucherRepository.findAll();
        long active = 0;
        long paused = 0;
        long expired = 0;

        for (Voucher v : all) {
            String cat = resolveStatusCategory(v, today);
            if ("EXPIRED".equals(cat)) {
                expired++;
            } else if ("PAUSED".equals(cat)) {
                paused++;
            } else {
                active++;
            }
        }

        VoucherStatsDto stats = VoucherStatsDto.builder()
                .totalVouchers(all.size())
                .activeVouchers(active)
                .pausedVouchers(paused)
                .expiredVouchers(expired)
                .build();

        return ResponseEntity.ok(ApiResponse.ok(stats, "Tải thống kê mã giảm giá thành công"));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<ApiResponse<AdminVoucherDto>> createVoucher(
            @Valid @RequestBody CreateVoucherRequest request) {

        LocalDate today = LocalDate.now(VN_ZONE);
        String code = request.getCode().trim().toUpperCase();
        if (voucherRepository.existsByMaVoucher(code)) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Mã voucher '" + code + "' đã tồn tại trong hệ thống"));
        }

        if (request.getExpiryDate() == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Vui lòng chọn ngày hết hạn cho mã voucher"));
        }
        if (request.getExpiryDate().isBefore(today)) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Ngày hết hạn voucher không thể nằm trong quá khứ"));
        }

        if (request.getDiscountPercent() == null || request.getDiscountPercent() < 1 || request.getDiscountPercent() > 100) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Phần trăm giảm giá phải từ 1% đến 100%"));
        }

        if (request.getMaxDiscountAmount() == null || request.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Mức giảm tối đa phải lớn hơn 0 ₫"));
        }

        Voucher voucher = Voucher.builder()
                .maVoucher(code)
                .phanTramGiam(request.getDiscountPercent())
                .giamToiDa(request.getMaxDiscountAmount())
                .ngayHetHan(request.getExpiryDate())
                .dangHoatDong(request.getActive() != null ? request.getActive() : true)
                .build();

        voucher = voucherRepository.save(voucher);
        log.info("Admin created new voucher: #{} {}", voucher.getId(), voucher.getMaVoucher());

        return ResponseEntity.ok(ApiResponse.ok(toDto(voucher, today), "Tạo mã voucher mới thành công"));
    }

    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<ApiResponse<AdminVoucherDto>> updateVoucher(
            @PathVariable Long id,
            @Valid @RequestBody UpdateVoucherRequest request) {

        LocalDate today = LocalDate.now(VN_ZONE);
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher với ID: " + id));

        if (request.getDiscountPercent() != null) {
            if (request.getDiscountPercent() < 1 || request.getDiscountPercent() > 100) {
                return ResponseEntity.badRequest().body(ApiResponse.error("Phần trăm giảm giá phải từ 1% đến 100%"));
            }
            voucher.setPhanTramGiam(request.getDiscountPercent());
        }
        if (request.getMaxDiscountAmount() != null) {
            if (request.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                return ResponseEntity.badRequest().body(ApiResponse.error("Mức giảm tối đa phải lớn hơn 0 ₫"));
            }
            voucher.setGiamToiDa(request.getMaxDiscountAmount());
        }
        if (request.getExpiryDate() != null) {
            if (request.getExpiryDate().isBefore(today)) {
                return ResponseEntity.badRequest().body(ApiResponse.error("Ngày hết hạn voucher không thể nằm trong quá khứ"));
            }
            voucher.setNgayHetHan(request.getExpiryDate());
        }
        if (request.getActive() != null) {
            boolean willExpire = voucher.getNgayHetHan() != null && voucher.getNgayHetHan().isBefore(today);
            if (request.getActive() && willExpire) {
                return ResponseEntity.badRequest().body(ApiResponse.error(
                        "Voucher '" + voucher.getMaVoucher() + "' đã hết hạn. Vui lòng gia hạn ngày sử dụng trước khi kích hoạt."
                ));
            }
            voucher.setDangHoatDong(request.getActive());
        }

        voucherRepository.save(voucher);
        log.info("Admin updated voucher #{}", id);

        return ResponseEntity.ok(ApiResponse.ok(toDto(voucher, today), "Cập nhật voucher thành công"));
    }

    @PutMapping("/{id}/status")
    @Transactional
    public ResponseEntity<ApiResponse<AdminVoucherDto>> toggleStatus(
            @PathVariable Long id,
            @RequestParam boolean active) {

        LocalDate today = LocalDate.now(VN_ZONE);
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher với ID: " + id));

        boolean isExpired = voucher.getNgayHetHan() != null && voucher.getNgayHetHan().isBefore(today);
        if (active && isExpired) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Voucher '" + voucher.getMaVoucher() + "' đã hết hạn (" + voucher.getNgayHetHan()
                            + "). Vui lòng bấm Sửa để gia hạn ngày sử dụng trước khi bật lại."
            ));
        }

        voucher.setDangHoatDong(active);
        voucherRepository.save(voucher);
        log.info("Admin set active status for voucher #{}: {}", id, active);

        return ResponseEntity.ok(ApiResponse.ok(toDto(voucher, today), "Cập nhật trạng thái voucher thành công"));
    }

    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<ApiResponse<Void>> deleteVoucher(@PathVariable Long id) {
        Voucher voucher = voucherRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy voucher với ID: " + id));

        long usedCount = donHangPhuKienRepository.countByVoucherId(id);
        if (usedCount > 0) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Không thể xóa mã voucher '" + voucher.getMaVoucher() + "' vì đã được áp dụng trong " + usedCount
                            + " đơn hàng. Vui lòng chuyển sang Tạm dừng để bảo toàn lịch sử đối soát."
            ));
        }

        voucherRepository.delete(voucher);
        log.info("Admin deleted voucher #{}", id);

        return ResponseEntity.ok(ApiResponse.ok(null, "Xóa mã voucher thành công"));
    }

    private String resolveStatusCategory(Voucher v, LocalDate today) {
        boolean isExpired = v.getNgayHetHan() != null && v.getNgayHetHan().isBefore(today);
        if (isExpired) {
            return "EXPIRED";
        }
        if (!v.isDangHoatDong()) {
            return "PAUSED";
        }
        return "ACTIVE";
    }

    private AdminVoucherDto toDto(Voucher v, LocalDate today) {
        String category = resolveStatusCategory(v, today);
        boolean isExpired = "EXPIRED".equals(category);

        String statusText;
        if (isExpired) {
            statusText = "Đã hết hạn";
        } else if ("PAUSED".equals(category)) {
            statusText = "Tạm dừng";
        } else {
            statusText = "Đang chạy";
        }

        long usedCount = donHangPhuKienRepository.countByVoucherId(v.getId());

        return AdminVoucherDto.builder()
                .id(v.getId())
                .code(v.getMaVoucher())
                .discountPercent(v.getPhanTramGiam())
                .maxDiscountAmount(v.getGiamToiDa())
                .expiryDate(v.getNgayHetHan())
                .active(v.isDangHoatDong())
                .statusText(statusText)
                .expired(isExpired)
                .usedOrderCount(usedCount)
                .build();
    }
}
