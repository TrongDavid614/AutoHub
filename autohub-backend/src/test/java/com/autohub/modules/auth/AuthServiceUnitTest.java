package com.autohub.modules.auth;

import com.autohub.common.exception.AppException;
import com.autohub.common.security.JwtTokenProvider;
import com.autohub.common.service.EmailService;
import com.autohub.core.enums.TrangThaiTaiKhoan;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.auth.dto.LoginResponse;
import com.autohub.modules.auth.dto.RegisterRequest;
import com.autohub.modules.auth.service.AuthService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceUnitTest {

    @Mock
    private NguoiDungRepository nguoiDungRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private EmailService emailService;

    @InjectMocks
    private AuthService authService;

    @Test
    @DisplayName("Đăng ký thành công với dữ liệu hợp lệ và chuẩn hóa SĐT +84")
    void registerSuccessWithNormalizedPhone() {
        RegisterRequest req = RegisterRequest.builder()
                .fullName("Trần Nam Sơn")
                .phoneNumber("+84912345678")
                .email("SOn.Tran@AutoHub.vn")
                .password("Test@1234")
                .agreeTerms(true)
                .build();

        when(nguoiDungRepository.existsByEmail("son.tran@autohub.vn")).thenReturn(false);
        when(nguoiDungRepository.existsBySoDienThoai("0912345678")).thenReturn(false);
        when(passwordEncoder.encode("Test@1234")).thenReturn("hashed_pw");
        when(nguoiDungRepository.save(any(NguoiDung.class))).thenAnswer(inv -> {
            NguoiDung saved = inv.getArgument(0);
            saved.setId(10L);
            saved.setTrangThaiTaiKhoan(TrangThaiTaiKhoan.HOAT_DONG);
            saved.setVaiTro(VaiTroNguoiDung.ROLE_CUSTOMER);
            return saved;
        });
        when(jwtTokenProvider.generateToken("son.tran@autohub.vn", "ROLE_CUSTOMER"))
                .thenReturn("mock-jwt-token");

        LoginResponse res = authService.register(req);

        assertNotNull(res);
        assertEquals("mock-jwt-token", res.getAccessToken());
        assertEquals("son.tran@autohub.vn", res.getUser().getEmail());
        assertEquals("0912345678", res.getUser().getPhoneNumber());
        verify(nguoiDungRepository).save(any(NguoiDung.class));
    }

    @Test
    @DisplayName("Đăng ký thất bại khi bỏ trống họ và tên")
    void registerFailsWhenFullNameBlank() {
        RegisterRequest req = RegisterRequest.builder()
                .fullName("   ")
                .phoneNumber("0912345678")
                .email("user@autohub.vn")
                .password("Test@1234")
                .build();

        AppException ex = assertThrows(AppException.class, () -> authService.register(req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Họ và tên không được để trống", ex.getMessage());
    }

    @Test
    @DisplayName("Đăng ký thất bại khi mật khẩu dưới 8 ký tự")
    void registerFailsWhenPasswordTooShort() {
        RegisterRequest req = RegisterRequest.builder()
                .fullName("Nguyễn Văn A")
                .phoneNumber("0912345678")
                .email("user@autohub.vn")
                .password("1234567")
                .build();

        AppException ex = assertThrows(AppException.class, () -> authService.register(req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Mật khẩu phải có tối thiểu 8 ký tự", ex.getMessage());
    }

    @Test
    @DisplayName("Đăng ký thất bại khi số điện thoại sai định dạng")
    void registerFailsWhenPhoneInvalid() {
        RegisterRequest req = RegisterRequest.builder()
                .fullName("Nguyễn Văn A")
                .phoneNumber("012345")
                .email("user@autohub.vn")
                .password("Test@1234")
                .build();

        AppException ex = assertThrows(AppException.class, () -> authService.register(req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertTrue(ex.getMessage().contains("Số điện thoại không hợp lệ"));
    }

    @Test
    @DisplayName("Đăng ký thất bại khi email đã tồn tại trong hệ thống")
    void registerFailsWhenEmailAlreadyExists() {
        RegisterRequest req = RegisterRequest.builder()
                .fullName("Nguyễn Văn A")
                .phoneNumber("0912345678")
                .email("existing@autohub.vn")
                .password("Test@1234")
                .build();

        when(nguoiDungRepository.existsByEmail("existing@autohub.vn")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> authService.register(req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Email này đã được sử dụng trên hệ thống AutoHub", ex.getMessage());
    }

    @Test
    @DisplayName("Đăng ký thất bại khi số điện thoại đã tồn tại trong hệ thống")
    void registerFailsWhenPhoneAlreadyExists() {
        RegisterRequest req = RegisterRequest.builder()
                .fullName("Nguyễn Văn A")
                .phoneNumber("0988888888")
                .email("new@autohub.vn")
                .password("Test@1234")
                .build();

        when(nguoiDungRepository.existsByEmail("new@autohub.vn")).thenReturn(false);
        when(nguoiDungRepository.existsBySoDienThoai("0988888888")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> authService.register(req));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("Số điện thoại này đã được sử dụng trên hệ thống AutoHub", ex.getMessage());
    }
}
