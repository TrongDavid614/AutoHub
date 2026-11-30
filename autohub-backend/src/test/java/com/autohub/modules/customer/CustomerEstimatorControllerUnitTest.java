package com.autohub.modules.customer;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.pricing.entity.BieuPhiLanBanh;
import com.autohub.core.pricing.entity.TinhThanh;
import com.autohub.core.pricing.repository.BieuPhiLanBanhRepository;
import com.autohub.core.pricing.repository.TinhThanhRepository;
import com.autohub.modules.customer.controller.CustomerEstimatorController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerEstimatorControllerUnitTest {

    @Mock
    private TinhThanhRepository tinhThanhRepository;

    @Mock
    private BieuPhiLanBanhRepository bieuPhiLanBanhRepository;

    @Mock
    private PhienBanXeRepository phienBanXeRepository;

    @InjectMocks
    private CustomerEstimatorController estimatorController;

    @Test
    @DisplayName("Dự toán lăn bánh xe thuần điện tại Vùng 1: miễn 100% lệ phí trước bạ và cộng phí biển số 20 triệu")
    void calculateRollingCostForElectricCarInRegion1() {
        PhienBanXe evCar = PhienBanXe.builder()
                .tenPhienBan("AutoHub GT-e Standard")
                .giaNiemYet(BigDecimal.valueOf(2490000000L))
                .loaiNhienLieu("Thuần điện")
                .build();
        evCar.setId(1L);

        TinhThanh hcm = TinhThanh.builder()
                .tenTinh("TP. Hồ Chí Minh")
                .phanVungBienSo("Vùng 1")
                .build();
        hcm.setId(2L);

        when(phienBanXeRepository.findById(1L)).thenReturn(Optional.of(evCar));
        when(tinhThanhRepository.findById(2L)).thenReturn(Optional.of(hcm));
        when(bieuPhiLanBanhRepository.findByTinhThanhId(2L)).thenReturn(Optional.empty());

        ResponseEntity<ApiResponse<Map<String, Object>>> res =
                estimatorController.calculateRollingCost(1L, 2L, null);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        Map<String, Object> data = res.getBody().getData();
        assertEquals(0, BigDecimal.ZERO.compareTo((BigDecimal) data.get("phiTruocBa")));
        assertEquals(0, BigDecimal.valueOf(20000000).compareTo((BigDecimal) data.get("phiCapBienSo")));
        assertEquals(0, BigDecimal.valueOf(2512773400L).compareTo((BigDecimal) data.get("tongChiPhiLanBanh")));
    }

    @Test
    @DisplayName("Dự toán lăn bánh xe xăng/hybrid tại Vùng 2: tính 10% lệ phí trước bạ và 1 triệu phí biển số")
    void calculateRollingCostForHybridCarInRegion2() {
        PhienBanXe hybridCar = PhienBanXe.builder()
                .tenPhienBan("Hyundai SantaFe Hybrid")
                .giaNiemYet(BigDecimal.valueOf(1369000000L))
                .loaiNhienLieu("Xăng Hybrid")
                .build();
        hybridCar.setId(4L);

        TinhThanh daNang = TinhThanh.builder()
                .tenTinh("Đà Nẵng")
                .phanVungBienSo("Vùng 2")
                .build();
        daNang.setId(3L);

        BieuPhiLanBanh feeRegion2 = BieuPhiLanBanh.builder()
                .tyLePhiTruocBa(10.0)
                .phiCapBienSo(BigDecimal.valueOf(1000000))
                .phiDangKiem(BigDecimal.valueOf(340000))
                .phiBaoTriDuongBo(BigDecimal.valueOf(1560000))
                .phiBaoHiemTNDS(BigDecimal.valueOf(873400))
                .build();

        when(phienBanXeRepository.findById(4L)).thenReturn(Optional.of(hybridCar));
        when(tinhThanhRepository.findById(3L)).thenReturn(Optional.of(daNang));
        when(bieuPhiLanBanhRepository.findByTinhThanhId(3L)).thenReturn(Optional.of(feeRegion2));

        ResponseEntity<ApiResponse<Map<String, Object>>> res =
                estimatorController.calculateRollingCost(4L, null, 3L);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        Map<String, Object> data = res.getBody().getData();
        assertEquals(0, BigDecimal.valueOf(136900000L).compareTo((BigDecimal) data.get("phiTruocBa")));
        assertEquals(0, BigDecimal.valueOf(1000000).compareTo((BigDecimal) data.get("phiCapBienSo")));
        assertEquals(0, BigDecimal.valueOf(1509673400L).compareTo((BigDecimal) data.get("tongChiPhiLanBanh")));
    }

    @Test
    @DisplayName("Báo lỗi khi không tìm thấy phiên bản xe cần dự toán")
    void throwExceptionWhenVariantNotFound() {
        when(phienBanXeRepository.findById(999L)).thenReturn(Optional.empty());

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> estimatorController.calculateRollingCost(999L, 1L, null)
        );
        assertTrue(ex.getMessage().contains("999"));
    }
}
