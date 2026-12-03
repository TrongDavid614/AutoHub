package com.autohub.modules.staff;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.showroom.entity.LichSuBaoDuongXeDemo;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.LichSuBaoDuongXeDemoRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.controller.StaffFleetController;
import com.autohub.modules.staff.dto.ScheduleDemoMaintenanceRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class StaffFleetControllerUnitTest {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Mock
    private XeDemoRepository xeDemoRepository;
    @Mock
    private LichSuBaoDuongXeDemoRepository maintenanceRepository;
    @Mock
    private NguoiDungRepository nguoiDungRepository;

    @InjectMocks
    private StaffFleetController controller;

    private XeDemo readyCar() {
        XeDemo car = XeDemo.builder()
                .bienSo("51K-773.09")
                .trangThai(TrangThaiXeDemo.SAN_SANG)
                .soOdoHienTai(5200)
                .build();
        car.setId(1L);
        return car;
    }

    @Test
    @DisplayName("Từ chối khi để trống ngày dự kiến hoàn tất trả xe")
    void rejectsBlankExpectedReturnDate() {
        when(xeDemoRepository.findById(1L)).thenReturn(Optional.of(readyCar()));

        ScheduleDemoMaintenanceRequest req = ScheduleDemoMaintenanceRequest.builder()
                .reason("Kiểm tra phanh")
                .expectedReturnDate("   ")
                .build();

        ResponseEntity<ApiResponse<String>> res = controller.scheduleMaintenance(1L, req, null);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        verify(xeDemoRepository, never()).save(any());
        verify(maintenanceRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối chuỗi rác hoặc ngày không tồn tại trên lịch (vd: abc, 31/02/2026)")
    void rejectsInvalidAndNonExistentCalendarDates() {
        when(xeDemoRepository.findById(1L)).thenReturn(Optional.of(readyCar()));

        for (String badDate : new String[]{"abc", "99/99/2026", "31/02/2026", "2026-02-30"}) {
            ScheduleDemoMaintenanceRequest req = ScheduleDemoMaintenanceRequest.builder()
                    .reason("Kiểm tra phanh")
                    .expectedReturnDate(badDate)
                    .build();

            ResponseEntity<ApiResponse<String>> res = controller.scheduleMaintenance(1L, req, null);
            assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode(), "Expected 400 for: " + badDate);
        }

        verify(xeDemoRepository, never()).save(any());
        verify(maintenanceRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối ngày dự kiến trả xe nhỏ hơn ngày hôm nay")
    void rejectsPastExpectedReturnDate() {
        when(xeDemoRepository.findById(1L)).thenReturn(Optional.of(readyCar()));
        String yesterday = LocalDate.now(VN_ZONE).minusDays(1).toString();

        ScheduleDemoMaintenanceRequest req = ScheduleDemoMaintenanceRequest.builder()
                .reason("Kiểm tra phanh")
                .expectedReturnDate(yesterday)
                .build();

        ResponseEntity<ApiResponse<String>> res = controller.scheduleMaintenance(1L, req, null);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        verify(xeDemoRepository, never()).save(any());
        verify(maintenanceRepository, never()).save(any());
    }

    @Test
    @DisplayName("Từ chối ngày dự kiến trả xe vượt quá 1 năm kể từ hôm nay")
    void rejectsDateBeyondOneYear() {
        when(xeDemoRepository.findById(1L)).thenReturn(Optional.of(readyCar()));
        String tooFar = LocalDate.now(VN_ZONE).plusYears(1).plusDays(1).toString();

        ScheduleDemoMaintenanceRequest req = ScheduleDemoMaintenanceRequest.builder()
                .reason("Kiểm tra phanh")
                .expectedReturnDate(tooFar)
                .build();

        ResponseEntity<ApiResponse<String>> res = controller.scheduleMaintenance(1L, req, null);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        verify(xeDemoRepository, never()).save(any());
        verify(maintenanceRepository, never()).save(any());
    }

    @Test
    @DisplayName("Chấp nhận ngày hợp lệ định dạng ISO (yyyy-MM-dd) từ hôm nay đến +1 năm")
    void acceptsValidIsoDate() {
        XeDemo car = readyCar();
        when(xeDemoRepository.findById(1L)).thenReturn(Optional.of(car));
        LocalDate target = LocalDate.now(VN_ZONE).plusDays(3);

        ScheduleDemoMaintenanceRequest req = ScheduleDemoMaintenanceRequest.builder()
                .reason("Bảo dưỡng mốc 10.000 km")
                .expectedReturnDate(target.toString())
                .build();

        ResponseEntity<ApiResponse<String>> res = controller.scheduleMaintenance(1L, req, null);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals(TrangThaiXeDemo.BAO_DUONG, car.getTrangThai());
        assertEquals(target, car.getNgayBaoDuongTiepTheo());

        ArgumentCaptor<LichSuBaoDuongXeDemo> captor = ArgumentCaptor.forClass(LichSuBaoDuongXeDemo.class);
        verify(maintenanceRepository).save(captor.capture());
        assertEquals(target, captor.getValue().getNgayDuKienHoanTat());
    }

    @Test
    @DisplayName("Chấp nhận ngày hợp lệ định dạng Việt Nam (dd/MM/yyyy)")
    void acceptsValidVietnameseDate() {
        XeDemo car = readyCar();
        when(xeDemoRepository.findById(1L)).thenReturn(Optional.of(car));
        LocalDate target = LocalDate.now(VN_ZONE);
        String vnFormatted = target.format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        ScheduleDemoMaintenanceRequest req = ScheduleDemoMaintenanceRequest.builder()
                .reason("Kiểm tra phanh nhanh trong ngày")
                .expectedReturnDate(vnFormatted)
                .build();

        ResponseEntity<ApiResponse<String>> res = controller.scheduleMaintenance(1L, req, null);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        ArgumentCaptor<LichSuBaoDuongXeDemo> captor = ArgumentCaptor.forClass(LichSuBaoDuongXeDemo.class);
        verify(maintenanceRepository).save(captor.capture());
        assertEquals(target, captor.getValue().getNgayDuKienHoanTat());
    }
}
