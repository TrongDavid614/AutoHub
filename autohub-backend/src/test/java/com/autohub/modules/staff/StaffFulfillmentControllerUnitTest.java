package com.autohub.modules.staff;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.repository.ChiTietDonHangRepository;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.enums.PhuongThucThanhToan;
import com.autohub.core.enums.TrangThaiDonHang;
import com.autohub.core.showroom.repository.TonKhoPhuKienShowroomRepository;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.controller.StaffFulfillmentController;
import com.autohub.modules.staff.dto.StaffFulfillmentOrderDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaffFulfillmentControllerUnitTest {

    @Mock
    private DonHangPhuKienRepository orderRepository;
    @Mock
    private ChiTietDonHangRepository orderItemRepository;
    @Mock
    private TonKhoPhuKienShowroomRepository tonKhoPhuKienShowroomRepository;
    @Mock
    private NguoiDungRepository nguoiDungRepository;

    @InjectMocks
    private StaffFulfillmentController controller;

    @Test
    @DisplayName("Truy vấn đơn hàng đóng gói theo thứ tự ngay_dat DESC, id DESC và trả về createdAt")
    void getFulfillmentOrdersUsesOrderedQueryAndMapsCreatedAt() {
        DonHangPhuKien newer = DonHangPhuKien.builder()
                .maDonHang("#AH-ACC-NEW")
                .diaChiGiaoHang("Q1, TP.HCM")
                .phuongThucThanhToan(PhuongThucThanhToan.SEPAY)
                .ngayDat(LocalDateTime.of(2026, 12, 2, 18, 0))
                .tongTien(BigDecimal.valueOf(1000000))
                .trangThai(TrangThaiDonHang.PAID)
                .build();
        newer.setId(20L);

        DonHangPhuKien older = DonHangPhuKien.builder()
                .maDonHang("#AH-ACC-OLD")
                .diaChiGiaoHang("Q7, TP.HCM")
                .phuongThucThanhToan(PhuongThucThanhToan.COD)
                .ngayDat(LocalDateTime.of(2026, 12, 1, 9, 30))
                .tongTien(BigDecimal.valueOf(500000))
                .trangThai(TrangThaiDonHang.PENDING)
                .build();
        older.setId(10L);

        when(orderRepository.findAllByOrderByNgayDatDescIdDesc()).thenReturn(List.of(newer, older));
        when(orderItemRepository.findByDonHangId(20L)).thenReturn(List.of());
        when(orderItemRepository.findByDonHangId(10L)).thenReturn(List.of());

        ResponseEntity<ApiResponse<List<StaffFulfillmentOrderDto>>> response = controller.getFulfillmentOrders(null);

        verify(orderRepository).findAllByOrderByNgayDatDescIdDesc();
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        List<StaffFulfillmentOrderDto> data = response.getBody().getData();
        assertEquals(2, data.size());
        assertEquals("#AH-ACC-NEW", data.get(0).getOrderCode());
        assertEquals("#AH-ACC-OLD", data.get(1).getOrderCode());
        assertNotNull(data.get(0).getCreatedAt());
        assertTrue(data.get(0).getCreatedAt().startsWith("2026-12-02T18:00:00"));
    }
}

