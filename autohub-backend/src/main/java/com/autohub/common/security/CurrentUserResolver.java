package com.autohub.common.security;

import com.autohub.common.exception.AppException;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CurrentUserResolver {

    private final NguoiDungRepository nguoiDungRepository;

    public NguoiDung requireAuthenticatedUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
                || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            throw new AppException("Yêu cầu đăng nhập để thực hiện thao tác này.", HttpStatus.UNAUTHORIZED);
        }
        return nguoiDungRepository.findByEmail(auth.getName())
                .orElseThrow(() -> new AppException("Không tìm thấy thông tin tài khoản đang đăng nhập.", HttpStatus.UNAUTHORIZED));
    }

    public NguoiDung findAuthenticatedUserOrNull() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
                || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            return null;
        }
        return nguoiDungRepository.findByEmail(auth.getName()).orElse(null);
    }

    public boolean isStaffOrAdmin(NguoiDung user) {
        return user != null && (user.getVaiTro() == VaiTroNguoiDung.ROLE_STAFF
                || user.getVaiTro() == VaiTroNguoiDung.ROLE_ADMIN);
    }

    public void assertOwnerOrStaff(NguoiDung owner, NguoiDung currentUser, String resourceLabel) {
        if (isStaffOrAdmin(currentUser)) {
            return;
        }
        if (owner == null || !owner.getId().equals(currentUser.getId())) {
            throw new AppException("Bạn không có quyền truy cập " + resourceLabel + " này.", HttpStatus.FORBIDDEN);
        }
    }
}
