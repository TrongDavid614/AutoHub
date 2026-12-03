package com.autohub.modules.admin;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.dto.PageResponseDto;
import com.autohub.core.enums.TrangThaiTaiKhoan;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.admin.controller.AdminUserRbacController;
import com.autohub.modules.admin.dto.AdminUserDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminUserRbacControllerUnitTest {

    @Mock
    private NguoiDungRepository nguoiDungRepository;
    @Mock
    private ShowroomRepository showroomRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private AdminUserRbacController controller;

    @Test
    @DisplayName("Sắp xếp danh sách người dùng theo vai trò ADMIN -> STAFF -> CUSTOMER -> null, sau đó ngayTao DESC (nullsLast), id DESC")
    void getAllUsersSortsByRolePriorityThenCreatedDateDescThenIdDesc() {
        LocalDateTime t1 = LocalDateTime.of(2026, 12, 1, 9, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 2, 10, 0);
        LocalDateTime t3 = LocalDateTime.of(2026, 12, 3, 11, 0);

        NguoiDung customerOld = buildUser(1L, "Customer Old", VaiTroNguoiDung.ROLE_CUSTOMER, t1);
        NguoiDung customerSameTimeLowId = buildUser(2L, "Customer Same Low", VaiTroNguoiDung.ROLE_CUSTOMER, t3);
        NguoiDung customerSameTimeHighId = buildUser(9L, "Customer Same High", VaiTroNguoiDung.ROLE_CUSTOMER, t3);
        NguoiDung customerNullDate = buildUser(10L, "Customer Null Date", VaiTroNguoiDung.ROLE_CUSTOMER, null);
        NguoiDung staffOld = buildUser(3L, "Staff Old", VaiTroNguoiDung.ROLE_STAFF, t1);
        NguoiDung staffNew = buildUser(8L, "Staff New", VaiTroNguoiDung.ROLE_STAFF, t2);
        NguoiDung adminOld = buildUser(4L, "Admin Old", VaiTroNguoiDung.ROLE_ADMIN, t1);
        NguoiDung adminNew = buildUser(7L, "Admin New", VaiTroNguoiDung.ROLE_ADMIN, t3);
        NguoiDung nullRole = buildUser(11L, "Unknown Role", null, t3);

        when(nguoiDungRepository.findAll()).thenReturn(List.of(
                customerOld,
                nullRole,
                staffOld,
                customerNullDate,
                customerSameTimeLowId,
                adminOld,
                staffNew,
                customerSameTimeHighId,
                adminNew
        ));

        ResponseEntity<ApiResponse<PageResponseDto<AdminUserDto>>> response =
                controller.getAllUsers(null, null, null, 0, 20);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        List<Long> orderedIds = response.getBody().getData().getItems()
                .stream()
                .map(AdminUserDto::getId)
                .toList();

        assertEquals(List.of(7L, 4L, 8L, 3L, 9L, 2L, 1L, 10L, 11L), orderedIds);
    }

    @Test
    @DisplayName("Phân trang áp dụng sau khi sắp xếp nên trang đầu hiển thị đúng nhóm ưu tiên mới nhất")
    void getAllUsersPaginatesAfterSorting() {
        LocalDateTime t1 = LocalDateTime.of(2026, 12, 1, 9, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 12, 3, 15, 0);

        NguoiDung customerOld = buildUser(1L, "Customer Old", VaiTroNguoiDung.ROLE_CUSTOMER, t1);
        NguoiDung customerNew = buildUser(50L, "Customer New", VaiTroNguoiDung.ROLE_CUSTOMER, t2);
        NguoiDung admin = buildUser(2L, "Admin", VaiTroNguoiDung.ROLE_ADMIN, t1);
        NguoiDung staff = buildUser(3L, "Staff", VaiTroNguoiDung.ROLE_STAFF, t1);

        when(nguoiDungRepository.findAll()).thenReturn(List.of(customerOld, customerNew, admin, staff));

        ResponseEntity<ApiResponse<PageResponseDto<AdminUserDto>>> page0 =
                controller.getAllUsers(null, null, null, 0, 3);

        assertEquals(HttpStatus.OK, page0.getStatusCode());
        assertNotNull(page0.getBody());
        List<Long> page0Ids = page0.getBody().getData().getItems()
                .stream()
                .map(AdminUserDto::getId)
                .toList();

        assertEquals(List.of(2L, 3L, 50L), page0Ids);
    }

    private NguoiDung buildUser(Long id, String name, VaiTroNguoiDung role, LocalDateTime createdAt) {
        NguoiDung user = NguoiDung.builder()
                .hoTen(name)
                .email("user" + id + "@autohub.vn")
                .vaiTro(role)
                .trangThaiTaiKhoan(TrangThaiTaiKhoan.HOAT_DONG)
                .isDeleted(false)
                .ngayTao(createdAt)
                .build();
        user.setId(id);
        return user;
    }
}
