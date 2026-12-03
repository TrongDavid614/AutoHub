package com.autohub.modules.staff.controller;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.dto.ChangeStaffPasswordRequest;
import com.autohub.modules.staff.dto.StaffProfileDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Comparator;
import java.util.Optional;

@RestController
@RequestMapping("/staff")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
@RequiredArgsConstructor
public class StaffProfileHandoverController {

    private final NguoiDungRepository nguoiDungRepository;
    private final PasswordEncoder passwordEncoder;

    @GetMapping("/profile")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<StaffProfileDto>> getMyProfile(Authentication authentication) {
        NguoiDung user = resolveCurrentUser(authentication);
        if (user == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Không tìm thấy hồ sơ nhân sự đang đăng nhập"));
        }

        StaffProfileDto dto = StaffProfileDto.builder()
                .id(user.getId())
                .staffCode(formatStaffCode(user))
                .fullName(user.getHoTen())
                .role(user.getVaiTro() != null ? user.getVaiTro().name() : "ROLE_STAFF")
                .roleLabel(formatRoleLabel(user.getVaiTro()))
                .showroomId(user.getShowroom() != null ? user.getShowroom().getId() : null)
                .showroomName(user.getShowroom() != null ? user.getShowroom().getTenShowroom() : "AutoHub Showroom")
                .email(user.getEmail())
                .phone(user.getSoDienThoai() != null ? user.getSoDienThoai() : "-")
                .accountStatus(user.getTrangThaiTaiKhoan() != null ? user.getTrangThaiTaiKhoan().name() : "HOAT_DONG")
                .build();

        return ResponseEntity.ok(ApiResponse.ok(dto, "Lấy hồ sơ nhân sự thành công"));
    }

    @PutMapping("/profile/password")
    @Transactional
    public ResponseEntity<ApiResponse<String>> changePassword(
            @Valid @RequestBody ChangeStaffPasswordRequest payload,
            Authentication authentication
    ) {
        NguoiDung user = resolveCurrentUser(authentication);
        if (user == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Không tìm thấy tài khoản nhân sự"));
        }
        if (!passwordEncoder.matches(payload.getCurrentPassword(), user.getMatKhauBam())) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Mật khẩu hiện tại không chính xác"));
        }

        user.setMatKhauBam(passwordEncoder.encode(payload.getNewPassword()));
        nguoiDungRepository.save(user);

        return ResponseEntity.ok(ApiResponse.ok("PASSWORD_UPDATED", "Đã cập nhật mật khẩu đăng nhập thành công"));
    }

    private NguoiDung resolveCurrentUser(Authentication authentication) {
        if (authentication != null && authentication.getName() != null) {
            Optional<NguoiDung> found = nguoiDungRepository.findByEmail(authentication.getName());
            if (found.isPresent()) {
                return found.get();
            }
        }
        return nguoiDungRepository.findAll().stream()
                .filter(u -> !u.isDeleted() && u.getVaiTro() == VaiTroNguoiDung.ROLE_STAFF)
                .min(Comparator.comparing(NguoiDung::getId))
                .orElse(null);
    }

    private String formatStaffCode(NguoiDung u) {
        if (u == null || u.getId() == null) return "STF-000";
        return "STF-" + String.format("%03d", u.getId());
    }

    private String formatRoleLabel(VaiTroNguoiDung role) {
        if (role == null) return "Tư Vấn Bán Hàng";
        return switch (role) {
            case ROLE_ADMIN -> "Quản Trị Viên Hệ Thống";
            case ROLE_STAFF -> "Tư Vấn Bán Hàng";
            default -> "Khách Hàng";
        };
    }
}
