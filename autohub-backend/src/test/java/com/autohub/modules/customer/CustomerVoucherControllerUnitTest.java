package com.autohub.modules.customer;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.pricing.entity.Voucher;
import com.autohub.core.pricing.repository.VoucherRepository;
import com.autohub.modules.customer.controller.CustomerVoucherController;
import com.autohub.modules.customer.controller.CustomerVoucherController.ValidateVoucherRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerVoucherControllerUnitTest {

    @Mock
    private VoucherRepository voucherRepository;

    @InjectMocks
    private CustomerVoucherController voucherController;

    @Test
    @DisplayName("Áp dụng voucher hợp lệ và giới hạn đúng mức giảm tối đa")
    void validateVoucherCapsAtMaxDiscount() {
        Voucher voucher = Voucher.builder()
                .maVoucher("AUTOHUB10")
                .phanTramGiam(10.0)
                .giamToiDa(BigDecimal.valueOf(500000))
                .dangHoatDong(true)
                .ngayHetHan(LocalDate.now().plusDays(10))
                .build();

        when(voucherRepository.findByMaVoucher("AUTOHUB10")).thenReturn(Optional.of(voucher));

        ValidateVoucherRequest req = new ValidateVoucherRequest();
        req.setCode("autohub10");
        req.setSubtotal(BigDecimal.valueOf(8000000));

        ResponseEntity<ApiResponse<Map<String, Object>>> response = voucherController.validateVoucher(req);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().isSuccess());
        assertEquals(BigDecimal.valueOf(500000), response.getBody().getData().get("discountAmount"));
    }

    @Test
    @DisplayName("Từ chối khi để trống mã voucher")
    void rejectEmptyVoucherCode() {
        ValidateVoucherRequest req = new ValidateVoucherRequest();
        req.setCode("   ");
        req.setSubtotal(BigDecimal.valueOf(2000000));

        ResponseEntity<ApiResponse<Map<String, Object>>> response = voucherController.validateVoucher(req);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertFalse(response.getBody().isSuccess());
    }

    @Test
    @DisplayName("Từ chối khi mã voucher không tồn tại")
    void rejectNonExistentVoucher() {
        when(voucherRepository.findByMaVoucher("KHONGCO")).thenReturn(Optional.empty());

        ValidateVoucherRequest req = new ValidateVoucherRequest();
        req.setCode("KHONGCO");
        req.setSubtotal(BigDecimal.valueOf(2000000));

        ResponseEntity<ApiResponse<Map<String, Object>>> response = voucherController.validateVoucher(req);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().getMessage().contains("không tồn tại"));
    }

    @Test
    @DisplayName("Từ chối khi mã voucher đã hết hạn sử dụng")
    void rejectExpiredVoucher() {
        Voucher expired = Voucher.builder()
                .maVoucher("EXPIRED20")
                .phanTramGiam(20.0)
                .giamToiDa(BigDecimal.valueOf(1000000))
                .dangHoatDong(true)
                .ngayHetHan(LocalDate.now().minusDays(1))
                .build();

        when(voucherRepository.findByMaVoucher("EXPIRED20")).thenReturn(Optional.of(expired));

        ValidateVoucherRequest req = new ValidateVoucherRequest();
        req.setCode("EXPIRED20");
        req.setSubtotal(BigDecimal.valueOf(3000000));

        ResponseEntity<ApiResponse<Map<String, Object>>> response = voucherController.validateVoucher(req);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().getMessage().contains("hết hạn"));
    }
}
