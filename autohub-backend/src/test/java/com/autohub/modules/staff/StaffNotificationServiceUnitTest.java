package com.autohub.modules.staff;

import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.accessory.repository.YeuCauDoiTraRepository;
import com.autohub.core.deposit.entity.PhieuDatCoc;
import com.autohub.core.deposit.repository.PhieuDatCocRepository;
import com.autohub.core.deposit.repository.YeuCauHoanCocRepository;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.entity.YeuCauTuVan;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.enums.TrangThaiDonHang;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.enums.TrangThaiPhieuCoc;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.enums.TrangThaiYeuCauTuVan;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.dto.StaffNotificationsResponseDto;
import com.autohub.modules.staff.service.StaffNotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaffNotificationServiceUnitTest {

    @Mock
    private PhieuDatCocRepository depositRepository;
    @Mock
    private YeuCauHoanCocRepository refundRepository;
    @Mock
    private YeuCauTuVanRepository consultationRepository;
    @Mock
    private LichHenLaiThuRepository testDriveRepository;
    @Mock
    private DonHangPhuKienRepository orderRepository;
    @Mock
    private YeuCauDoiTraRepository returnRepository;
    @Mock
    private XeDemoRepository xeDemoRepository;
    @Mock
    private NguoiDungRepository nguoiDungRepository;

    @InjectMocks
    private StaffNotificationService service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "depositExpiryWarningHours", 6);
        ReflectionTestUtils.setField(service, "testDriveUpcomingHours", 2);
        ReflectionTestUtils.setField(service, "demoMaintenanceWarningDays", 7);
        ReflectionTestUtils.setField(service, "demoOdoMilestoneKm", 10000);
        ReflectionTestUtils.setField(service, "demoOdoWarningKm", 500);
        ReflectionTestUtils.setField(service, "maxItems", 20);

        when(depositRepository.findAll()).thenReturn(List.of());
        when(refundRepository.findAll()).thenReturn(List.of());
        when(consultationRepository.findAll()).thenReturn(List.of());
        when(testDriveRepository.findAll()).thenReturn(List.of());
        when(orderRepository.findAll()).thenReturn(List.of());
        when(returnRepository.findAll()).thenReturn(List.of());
        when(xeDemoRepository.findAll()).thenReturn(List.of());
    }

    @Test
    @DisplayName("Mỗi phiếu cọc chỉ tạo đúng 1 thẻ ưu tiên cao nhất và không đếm trùng")
    void depositDeduplicatesExpiringAndNeedVinIntoSingleCard() {
        LocalDateTime nowVn = ZonedDateTime.now(StaffNotificationService.VN_ZONE).toLocalDateTime();
        PhieuDatCoc dep = PhieuDatCoc.builder()
                .maPhieuCoc("#DEP-1001")
                .soTienCoc(BigDecimal.valueOf(20000000))
                .trangThai(TrangThaiPhieuCoc.PAID)
                .hanGiuXe(nowVn.plusHours(3))
                .xeDinhDanh(null)
                .build();
        dep.setId(1001L);

        when(depositRepository.findAll()).thenReturn(List.of(dep));

        StaffNotificationsResponseDto res = service.buildNotifications(null, null);

        assertEquals(1L, res.getCount());
        assertEquals(1, res.getItems().size());
        assertEquals("DEPOSIT_EXPIRING_NEED_VIN", res.getItems().get(0).getType());
        assertEquals("RED", res.getItems().get(0).getPriorityGroup());
        assertTrue(res.getItems().get(0).getTargetPath().contains("open=1001"));
    }

    @Test
    @DisplayName("Bỏ qua lịch lái thử ngày cũ và xe Demo ngoài ngưỡng ODO / bảo dưỡng")
    void ignoresPastTestDrivesAndAlertsNearOdoOrUpcomingWindow() {
        LocalDateTime nowVn = ZonedDateTime.now(StaffNotificationService.VN_ZONE).toLocalDateTime();
        LocalDate todayVn = nowVn.toLocalDate();

        LichHenLaiThu pastConfirmed = LichHenLaiThu.builder()
                .trangThai(TrangThaiLichHen.CONFIRMED)
                .thoiGianHen(nowVn.minusDays(2))
                .build();
        pastConfirmed.setId(1L);

        LichHenLaiThu upcomingConfirmed = LichHenLaiThu.builder()
                .trangThai(TrangThaiLichHen.CONFIRMED)
                .thoiGianHen(nowVn.plusMinutes(45))
                .hoTenKhach("Khách Hôm Nay")
                .build();
        upcomingConfirmed.setId(2L);

        XeDemo okDemo = XeDemo.builder()
                .bienSo("51K-111.11")
                .soOdoHienTai(3200)
                .ngayBaoDuongTiepTheo(todayVn.plusDays(30))
                .trangThai(TrangThaiXeDemo.SAN_SANG)
                .dangHoatDong(true)
                .build();
        okDemo.setId(10L);

        XeDemo nearOdoDemo = XeDemo.builder()
                .bienSo("51K-999.99")
                .soOdoHienTai(9650)
                .trangThai(TrangThaiXeDemo.SAN_SANG)
                .dangHoatDong(true)
                .build();
        nearOdoDemo.setId(11L);

        when(testDriveRepository.findAll()).thenReturn(List.of(pastConfirmed, upcomingConfirmed));
        when(xeDemoRepository.findAll()).thenReturn(List.of(okDemo, nearOdoDemo));

        StaffNotificationsResponseDto res = service.buildNotifications(null, null);

        assertEquals(2L, res.getCount());
        assertEquals("TEST_DRIVE_UPCOMING", res.getItems().get(0).getType());
        assertEquals("FLEET_MAINTENANCE", res.getItems().get(1).getType());
        assertTrue(res.getItems().get(1).getBadgeLabel().contains("350 km"));
    }

    @Test
    @DisplayName("Cắt tối đa 20 thẻ nhưng count vẫn giữ tổng thật và nhóm RED luôn đứng trước")
    void capsItemsAt20WhilePreservingTrueTotalCountAndRedPriority() {
        LocalDateTime nowVn = ZonedDateTime.now(StaffNotificationService.VN_ZONE).toLocalDateTime();
        List<DonHangPhuKien> orders = new ArrayList<>();
        for (long i = 1; i <= 24; i++) {
            DonHangPhuKien o = DonHangPhuKien.builder()
                    .maDonHang("#ORD-" + i)
                    .hoTenNguoiNhan("Khách " + i)
                    .trangThai(TrangThaiDonHang.PENDING)
                    .ngayDat(nowVn.minusMinutes(i))
                    .build();
            o.setId(i);
            orders.add(o);
        }

        YeuCauTuVan lead = YeuCauTuVan.builder()
                .hoTen("Khách Quá Hẹn")
                .soDienThoai("0912345678")
                .khungGioTiepNhan("08:00 - 10:00")
                .ngayGui(nowVn.minusDays(1))
                .trangThai(TrangThaiYeuCauTuVan.PENDING)
                .build();
        lead.setId(500L);

        when(orderRepository.findAll()).thenReturn(orders);
        when(consultationRepository.findAll()).thenReturn(List.of(lead));

        StaffNotificationsResponseDto res = service.buildNotifications(null, null);

        assertEquals(25L, res.getCount());
        assertEquals(20, res.getItems().size());
        assertEquals(5L, res.getRemainingCount());
        assertEquals("LEAD_OVERDUE", res.getItems().get(0).getType());
        assertEquals("RED", res.getItems().get(0).getPriorityGroup());
    }
}

