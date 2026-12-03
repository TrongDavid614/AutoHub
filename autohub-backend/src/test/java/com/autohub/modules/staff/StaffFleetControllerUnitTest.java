package com.autohub.modules.staff;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.showroom.entity.LichSuBaoDuongXeDemo;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.LichSuBaoDuongXeDemoRepository;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.controller.StaffFleetController;
import com.autohub.modules.staff.dto.CreateStaffDemoCarRequest;
import com.autohub.modules.staff.dto.DemoFleetCarDto;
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
import java.util.List;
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
    @Mock
    private PhienBanXeRepository phienBanXeRepository;
    @Mock
    private ShowroomRepository showroomRepository;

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

    @Test
    @DisplayName("Từ chối thêm xe khi trùng biển số hoặc ODO âm hoặc ngày bảo dưỡng lần tới nhỏ hơn gần nhất")
    void rejectsInvalidCreateDemoCarPayloads() {
        LocalDate today = LocalDate.now(VN_ZONE);

        // 1. Blank license plate
        ResponseEntity<ApiResponse<DemoFleetCarDto>> blankPlateRes = controller.createDemoCar(
                CreateStaffDemoCarRequest.builder().licensePlate(" ").build(), null
        );
        assertEquals(HttpStatus.BAD_REQUEST, blankPlateRes.getStatusCode());

        // 2. Duplicate license plate
        when(xeDemoRepository.existsByBienSoIgnoreCase("51K-773.09")).thenReturn(true);
        ResponseEntity<ApiResponse<DemoFleetCarDto>> dupPlateRes = controller.createDemoCar(
                CreateStaffDemoCarRequest.builder()
                        .licensePlate("51k-773.09")
                        .carModelId(7L)
                        .currentOdo(1000)
                        .lastMaintenanceDate(today.minusDays(5).toString())
                        .nextMaintenanceDate(today.plusDays(30).toString())
                        .build(),
                null
        );
        assertEquals(HttpStatus.BAD_REQUEST, dupPlateRes.getStatusCode());

        // 3. Negative ODO
        PhienBanXe model = PhienBanXe.builder().tenPhienBan("VinFast VF8 Plus AWD").dangHoatDong(true).isDeleted(false).build();
        model.setId(7L);
        when(xeDemoRepository.existsByBienSoIgnoreCase("51K-999.01")).thenReturn(false);
        when(phienBanXeRepository.findById(7L)).thenReturn(Optional.of(model));
        ResponseEntity<ApiResponse<DemoFleetCarDto>> negOdoRes = controller.createDemoCar(
                CreateStaffDemoCarRequest.builder()
                        .licensePlate("51K-999.01")
                        .carModelId(7L)
                        .currentOdo(-10)
                        .lastMaintenanceDate(today.minusDays(5).toString())
                        .nextMaintenanceDate(today.plusDays(30).toString())
                        .build(),
                null
        );
        assertEquals(HttpStatus.BAD_REQUEST, negOdoRes.getStatusCode());

        // 4. Next maintenance date before last maintenance date
        ResponseEntity<ApiResponse<DemoFleetCarDto>> badRangeRes = controller.createDemoCar(
                CreateStaffDemoCarRequest.builder()
                        .licensePlate("51K-999.01")
                        .carModelId(7L)
                        .currentOdo(500)
                        .lastMaintenanceDate(today.minusDays(2).toString())
                        .nextMaintenanceDate(today.minusDays(10).toString())
                        .build(),
                null
        );
        assertEquals(HttpStatus.BAD_REQUEST, badRangeRes.getStatusCode());
        verify(xeDemoRepository, never()).save(any());
    }

    @Test
    @DisplayName("Thêm xe mới thành công lưu xuống DB và trả về DemoFleetCarDto")
    void createsDemoCarSuccessfully() {
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate lastDate = today.minusDays(10);
        LocalDate nextDate = today.plusMonths(3);

        PhienBanXe model = PhienBanXe.builder()
                .tenPhienBan("VinFast VF8 Plus AWD")
                .dangHoatDong(true)
                .isDeleted(false)
                .build();
        model.setId(7L);

        Showroom showroom = Showroom.builder().tenShowroom("AutoHub Quận 7 - TP. Hồ Chí Minh").build();
        showroom.setId(2L);

        when(xeDemoRepository.existsByBienSoIgnoreCase("51K-888.99")).thenReturn(false);
        when(phienBanXeRepository.findById(7L)).thenReturn(Optional.of(model));
        when(showroomRepository.findAllByOrderByIdAsc()).thenReturn(List.of(showroom));
        when(xeDemoRepository.save(any(XeDemo.class))).thenAnswer(inv -> {
            XeDemo entity = inv.getArgument(0);
            entity.setId(99L);
            return entity;
        });

        ResponseEntity<ApiResponse<DemoFleetCarDto>> res = controller.createDemoCar(
                CreateStaffDemoCarRequest.builder()
                        .licensePlate(" 51k-888.99 ")
                        .carModelId(7L)
                        .currentOdo(3200)
                        .lastMaintenanceDate(lastDate.toString())
                        .nextMaintenanceDate(nextDate.toString())
                        .build(),
                null
        );

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        DemoFleetCarDto dto = res.getBody().getData();
        assertEquals("99", dto.getId());
        assertEquals("51K-888.99", dto.getLicensePlate());
        assertEquals("VinFast VF8 Plus AWD", dto.getCarModel());
        assertEquals(3200, dto.getCurrentOdo());
        assertEquals("SAN_SANG", dto.getStatus());
        assertEquals(lastDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), dto.getLastMaintenanceDate());
        assertEquals(nextDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), dto.getNextMaintenanceDate());
    }

    @Test
    @DisplayName("Cho phép thêm xe mới thành công khi để trống ngày bảo dưỡng gần nhất")
    void createsDemoCarSuccessfullyWithoutLastMaintenanceDate() {
        LocalDate today = LocalDate.now(VN_ZONE);
        LocalDate nextDate = today.plusMonths(3);

        PhienBanXe model = PhienBanXe.builder()
                .tenPhienBan("VinFast VF8 Plus AWD")
                .dangHoatDong(true)
                .isDeleted(false)
                .build();
        model.setId(7L);

        Showroom showroom = Showroom.builder().tenShowroom("AutoHub Quận 7 - TP. Hồ Chí Minh").build();
        showroom.setId(2L);

        when(xeDemoRepository.existsByBienSoIgnoreCase("51K-777.88")).thenReturn(false);
        when(phienBanXeRepository.findById(7L)).thenReturn(Optional.of(model));
        when(showroomRepository.findAllByOrderByIdAsc()).thenReturn(List.of(showroom));
        when(xeDemoRepository.save(any(XeDemo.class))).thenAnswer(inv -> {
            XeDemo entity = inv.getArgument(0);
            entity.setId(100L);
            return entity;
        });

        ResponseEntity<ApiResponse<DemoFleetCarDto>> res = controller.createDemoCar(
                CreateStaffDemoCarRequest.builder()
                        .licensePlate("51K-777.88")
                        .carModelId(7L)
                        .currentOdo(0)
                        .lastMaintenanceDate(null)
                        .nextMaintenanceDate(nextDate.toString())
                        .build(),
                null
        );

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        DemoFleetCarDto dto = res.getBody().getData();
        assertEquals("51K-777.88", dto.getLicensePlate());
        assertEquals("-", dto.getLastMaintenanceDate());
        assertEquals(nextDate.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")), dto.getNextMaintenanceDate());
    }
}
