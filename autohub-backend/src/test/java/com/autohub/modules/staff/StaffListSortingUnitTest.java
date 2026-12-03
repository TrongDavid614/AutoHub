package com.autohub.modules.staff;

import com.autohub.common.dto.ApiResponse;
import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.entity.YeuCauDoiTra;
import com.autohub.core.accessory.repository.ChiTietDonHangRepository;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.accessory.repository.PhuKienRepository;
import com.autohub.core.accessory.repository.YeuCauDoiTraRepository;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.car.repository.XeDinhDanhRepository;
import com.autohub.core.deposit.entity.PhieuDatCoc;
import com.autohub.core.deposit.entity.YeuCauHoanCoc;
import com.autohub.core.deposit.repository.PhieuDatCocRepository;
import com.autohub.core.deposit.repository.YeuCauHoanCocRepository;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.entity.YeuCauTuVan;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.engagement.repository.NhatKyTuVanRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.enums.TrangThaiDoiTra;
import com.autohub.core.enums.TrangThaiHoanCoc;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.enums.TrangThaiPhieuCoc;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.enums.TrangThaiYeuCauTuVan;
import com.autohub.core.showroom.entity.PhieuDieuChuyenPhuKien;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.LichSuBaoDuongXeDemoRepository;
import com.autohub.core.showroom.repository.PhieuDieuChuyenPhuKienRepository;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.showroom.repository.TonKhoPhuKienShowroomRepository;
import com.autohub.core.showroom.repository.TonKhoXeRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.controller.StaffConsultationController;
import com.autohub.modules.staff.controller.StaffDepositVinController;
import com.autohub.modules.staff.controller.StaffFleetController;
import com.autohub.modules.staff.controller.StaffRefundController;
import com.autohub.modules.staff.controller.StaffReturnController;
import com.autohub.modules.staff.controller.StaffStockController;
import com.autohub.modules.staff.controller.StaffTestDriveController;
import com.autohub.modules.staff.controller.StaffWorkspaceController;
import com.autohub.modules.staff.dto.DemoFleetCarDto;
import com.autohub.modules.staff.dto.StaffConsultationDto;
import com.autohub.modules.staff.dto.StaffDepositDto;
import com.autohub.modules.staff.dto.StaffRefundDocketDto;
import com.autohub.modules.staff.dto.StaffReturnItemDto;
import com.autohub.modules.staff.dto.StaffTestDriveDto;
import com.autohub.modules.staff.dto.StaffWorkspaceDto;
import com.autohub.modules.staff.dto.StockTransferTicketDto;
import com.autohub.modules.staff.service.StaffNotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class StaffListSortingUnitTest {

    @Mock private YeuCauTuVanRepository consultationRepository;
    @Mock private TonKhoXeRepository tonKhoXeRepository;
    @Mock private XeDemoRepository xeDemoRepository;
    @Mock private NhatKyTuVanRepository nhatKyTuVanRepository;
    @Mock private NguoiDungRepository nguoiDungRepository;
    @Mock private ChatClient chatClient;

    @Mock private LichHenLaiThuRepository testDriveRepository;
    @Mock private PhieuDatCocRepository depositRepository;
    @Mock private XeDinhDanhRepository xeDinhDanhRepository;
    @Mock private YeuCauHoanCocRepository refundRepository;
    @Mock private YeuCauDoiTraRepository returnRepository;
    @Mock private DonHangPhuKienRepository orderRepository;
    @Mock private ChiTietDonHangRepository orderItemRepository;
    @Mock private LichSuBaoDuongXeDemoRepository maintenanceRepository;
    @Mock private PhienBanXeRepository phienBanXeRepository;
    @Mock private PhuKienRepository phuKienRepository;
    @Mock private ShowroomRepository showroomRepository;
    @Mock private TonKhoPhuKienShowroomRepository tonKhoPhuKienShowroomRepository;
    @Mock private PhieuDieuChuyenPhuKienRepository phieuDieuChuyenPhuKienRepository;
    @Mock private StaffNotificationService staffNotificationService;

    @Test
    @DisplayName("CRM Consultations queries ngay_gui DESC, id DESC and exposes ISO createdAt")
    void consultationsUseOrderedQueryAndCreatedAt() {
        StaffConsultationController controller = new StaffConsultationController(
                consultationRepository, tonKhoXeRepository, xeDemoRepository,
                nhatKyTuVanRepository, nguoiDungRepository, chatClient
        );
        YeuCauTuVan newer = YeuCauTuVan.builder()
                .hoTen("Nguyen Moi")
                .ngayGui(LocalDateTime.of(2026, 12, 2, 16, 0))
                .trangThai(TrangThaiYeuCauTuVan.PENDING)
                .build();
        newer.setId(20L);
        YeuCauTuVan older = YeuCauTuVan.builder()
                .hoTen("Nguyen Cu")
                .ngayGui(LocalDateTime.of(2026, 12, 1, 9, 0))
                .trangThai(TrangThaiYeuCauTuVan.PENDING)
                .build();
        older.setId(10L);

        when(consultationRepository.findAllByOrderByNgayGuiDescIdDesc()).thenReturn(List.of(newer, older));

        ResponseEntity<ApiResponse<List<StaffConsultationDto>>> res = controller.getConsultations();
        verify(consultationRepository).findAllByOrderByNgayGuiDescIdDesc();
        List<StaffConsultationDto> data = res.getBody().getData();
        assertEquals(2, data.size());
        assertEquals("20", data.get(0).getId());
        assertTrue(data.get(0).getCreatedAt().startsWith("2026-12-02T16:00:00"));
    }

    @Test
    @DisplayName("Test drives query ngay_tao DESC, id DESC and expose ISO createdAt")
    void testDrivesUseOrderedQueryAndCreatedAt() {
        StaffTestDriveController controller = new StaffTestDriveController(testDriveRepository, xeDemoRepository);
        LichHenLaiThu newer = LichHenLaiThu.builder()
                .hoTenKhach("Khach Moi")
                .thoiGianHen(LocalDateTime.of(2026, 12, 5, 10, 0))
                .ngayTao(LocalDateTime.of(2026, 12, 2, 17, 0))
                .trangThai(TrangThaiLichHen.PENDING)
                .build();
        newer.setId(5L);

        when(testDriveRepository.findAllByOrderByNgayTaoDescIdDesc()).thenReturn(List.of(newer));

        ResponseEntity<ApiResponse<List<StaffTestDriveDto>>> res = controller.getTestDriveBookings();
        verify(testDriveRepository).findAllByOrderByNgayTaoDescIdDesc();
        assertTrue(res.getBody().getData().get(0).getCreatedAt().startsWith("2026-12-02T17:00:00"));
    }

    @Test
    @DisplayName("Deposits, Refunds, Returns, Fleet, Transfers use ordered queries")
    void remainingModulesUseOrderedQueries() {
        StaffDepositVinController depositController = new StaffDepositVinController(depositRepository, xeDinhDanhRepository);
        PhieuDatCoc dep = PhieuDatCoc.builder()
                .maPhieuCoc("#DEP-1")
                .soTienCoc(BigDecimal.valueOf(20000000))
                .ngayDatCoc(LocalDateTime.of(2026, 12, 2, 15, 0))
                .trangThai(TrangThaiPhieuCoc.PAID)
                .build();
        dep.setId(30L);
        when(depositRepository.findAllByOrderByNgayDatCocDescIdDesc()).thenReturn(List.of(dep));

        ResponseEntity<ApiResponse<List<StaffDepositDto>>> depRes = depositController.getDepositsForAudit();
        verify(depositRepository).findAllByOrderByNgayDatCocDescIdDesc();
        assertTrue(depRes.getBody().getData().get(0).getCreatedAt().startsWith("2026-12-02T15:00:00"));

        StaffRefundController refundController = new StaffRefundController(refundRepository, depositRepository, xeDinhDanhRepository);
        YeuCauHoanCoc refund = YeuCauHoanCoc.builder()
                .phieuDatCoc(dep)
                .ngayGui(LocalDateTime.of(2026, 12, 2, 14, 0))
                .trangThai(TrangThaiHoanCoc.PENDING)
                .build();
        refund.setId(31L);
        when(refundRepository.findAllByOrderByNgayGuiDescIdDesc()).thenReturn(List.of(refund));

        ResponseEntity<ApiResponse<List<StaffRefundDocketDto>>> refundRes = refundController.getRefundDockets();
        verify(refundRepository).findAllByOrderByNgayGuiDescIdDesc();
        assertTrue(refundRes.getBody().getData().get(0).getCreatedAt().startsWith("2026-12-02T14:00:00"));

        StaffReturnController returnController = new StaffReturnController(returnRepository, orderRepository, orderItemRepository);
        DonHangPhuKien order = DonHangPhuKien.builder().maDonHang("#ACC-1").build();
        order.setId(40L);
        YeuCauDoiTra ret = YeuCauDoiTra.builder()
                .donHang(order)
                .ngayGui(LocalDateTime.of(2026, 12, 2, 13, 0))
                .trangThai(TrangThaiDoiTra.PENDING)
                .build();
        ret.setId(41L);
        when(returnRepository.findAllByOrderByNgayGuiDescIdDesc()).thenReturn(List.of(ret));

        ResponseEntity<ApiResponse<List<StaffReturnItemDto>>> returnRes = returnController.getReturnItems();
        verify(returnRepository).findAllByOrderByNgayGuiDescIdDesc();
        assertTrue(returnRes.getBody().getData().get(0).getCreatedAt().startsWith("2026-12-02T13:00:00"));

        StaffFleetController fleetController = new StaffFleetController(
                xeDemoRepository, maintenanceRepository, nguoiDungRepository, phienBanXeRepository, showroomRepository
        );
        XeDemo demo = XeDemo.builder().bienSo("51K-999.99").trangThai(TrangThaiXeDemo.SAN_SANG).build();
        demo.setId(50L);
        when(xeDemoRepository.findAllByOrderByIdDesc()).thenReturn(List.of(demo));

        ResponseEntity<ApiResponse<List<DemoFleetCarDto>>> fleetRes = fleetController.getDemoFleet();
        verify(xeDemoRepository).findAllByOrderByIdDesc();
        assertEquals("50", fleetRes.getBody().getData().get(0).getId());

        StaffStockController stockController = new StaffStockController(
                phuKienRepository, showroomRepository, tonKhoPhuKienShowroomRepository,
                phieuDieuChuyenPhuKienRepository, nguoiDungRepository
        );
        PhuKien pk = new PhuKien();
        pk.setId(1L);
        pk.setTenPhuKien("Sac 22kW");
        Showroom fromSr = new Showroom();
        fromSr.setId(1L);
        fromSr.setTenShowroom("SR Q7");
        Showroom toSr = new Showroom();
        toSr.setId(2L);
        toSr.setTenShowroom("SR HN");
        PhieuDieuChuyenPhuKien ticket = PhieuDieuChuyenPhuKien.builder()
                .maPhieuChuyen("TRF-1")
                .phuKien(pk)
                .showroomXuat(fromSr)
                .showroomNhap(toSr)
                .soLuong(2)
                .ngayTao(LocalDateTime.of(2026, 12, 2, 12, 0))
                .trangThai("DANG_VAN_CHUYEN")
                .build();
        ticket.setId(60L);
        when(phieuDieuChuyenPhuKienRepository.findAllByOrderByNgayTaoDescIdDesc()).thenReturn(List.of(ticket));

        ResponseEntity<ApiResponse<List<StockTransferTicketDto>>> stockRes = stockController.getTransferTickets();
        verify(phieuDieuChuyenPhuKienRepository).findAllByOrderByNgayTaoDescIdDesc();
        assertEquals("TRF-1", stockRes.getBody().getData().get(0).getTransferCode());
    }

    @Test
    @DisplayName("Workspace metrics query ordered lists and populate ISO createdAt")
    void workspaceUsesOrderedQueries() {
        StaffWorkspaceController controller = new StaffWorkspaceController(
                consultationRepository, testDriveRepository, depositRepository,
                orderRepository, refundRepository, staffNotificationService
        );
        LichHenLaiThu td = LichHenLaiThu.builder()
                .hoTenKhach("Khach WS")
                .ngayTao(LocalDateTime.of(2026, 12, 2, 11, 0))
                .thoiGianHen(LocalDateTime.of(2026, 12, 5, 10, 0))
                .trangThai(TrangThaiLichHen.PENDING)
                .build();
        td.setId(70L);
        PhieuDatCoc dep = PhieuDatCoc.builder()
                .maPhieuCoc("#DEP-WS")
                .soTienCoc(BigDecimal.valueOf(20000000))
                .ngayDatCoc(LocalDateTime.of(2026, 12, 2, 10, 30))
                .trangThai(TrangThaiPhieuCoc.PAID)
                .build();
        dep.setId(71L);

        when(consultationRepository.findAllByOrderByNgayGuiDescIdDesc()).thenReturn(List.of());
        when(testDriveRepository.findAllByOrderByNgayTaoDescIdDesc()).thenReturn(List.of(td));
        when(depositRepository.findAllByOrderByNgayDatCocDescIdDesc()).thenReturn(List.of(dep));
        when(orderRepository.findAllByOrderByNgayDatDescIdDesc()).thenReturn(List.of());
        when(refundRepository.findAllByOrderByNgayGuiDescIdDesc()).thenReturn(List.of());

        ResponseEntity<ApiResponse<StaffWorkspaceDto>> res = controller.getWorkspaceMetrics();
        verify(consultationRepository).findAllByOrderByNgayGuiDescIdDesc();
        verify(testDriveRepository).findAllByOrderByNgayTaoDescIdDesc();
        verify(depositRepository).findAllByOrderByNgayDatCocDescIdDesc();
        verify(orderRepository).findAllByOrderByNgayDatDescIdDesc();
        verify(refundRepository).findAllByOrderByNgayGuiDescIdDesc();

        StaffWorkspaceDto body = res.getBody().getData();
        assertTrue(body.getTodayTimeline().get(0).getCreatedAt().startsWith("2026-12-02T11:00:00"));
        assertTrue(body.getUrgentDeposits().get(0).getCreatedAt().startsWith("2026-12-02T10:30:00"));
    }
}

