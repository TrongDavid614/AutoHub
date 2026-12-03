package com.autohub.core.ai;

import com.autohub.common.security.CurrentUserResolver;
import com.autohub.core.accessory.entity.ChiTietDonHang;
import com.autohub.core.accessory.entity.ChiTietGioHang;
import com.autohub.core.accessory.entity.ChiTietGioHangId;
import com.autohub.core.accessory.entity.DanhMucPhuKien;
import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.entity.GioHang;
import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.entity.PhuongThucVanChuyen;
import com.autohub.core.accessory.repository.ChiTietDonHangRepository;
import com.autohub.core.accessory.repository.ChiTietGioHangRepository;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.accessory.repository.GioHangRepository;
import com.autohub.core.accessory.repository.PhuKienRepository;
import com.autohub.core.accessory.repository.PhuongThucVanChuyenRepository;
import com.autohub.core.ai.dto.AiChatMessageDto;
import com.autohub.core.ai.dto.AiChatRequest;
import com.autohub.core.ai.dto.AiRouteDecision;
import com.autohub.core.ai.dto.AiRouteDecision.AiIntent;
import com.autohub.core.ai.executor.AccessoryExecutor;
import com.autohub.core.ai.executor.CarCatalogExecutor;
import com.autohub.core.ai.executor.DepositPolicyExecutor;
import com.autohub.core.ai.executor.TestDriveBookingExecutor;
import com.autohub.core.ai.router.AiQueryRouter;
import com.autohub.core.ai.service.AiOrchestratorService;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool;
import com.autohub.core.ai.tools.AccessoryOrderTool;
import com.autohub.core.ai.tools.BookTestDriveTool;
import com.autohub.core.ai.tools.CheckDepositPaymentTool;
import com.autohub.core.ai.tools.CreateCarDepositTool;
import com.autohub.core.ai.tools.CreateCarDepositTool.DepositActionResult;
import com.autohub.core.car.entity.DongXe;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.repository.HinhAnhXeRepository;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.engagement.repository.NhatKyTuVanRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.enums.PhuongThucThanhToan;
import com.autohub.core.enums.TrangThaiDonHang;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.core.user.repository.NhatKyHanhViRepository;
import com.autohub.core.user.repository.SoDiaChiRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.springframework.ai.vectorstore.VectorStore;

@ExtendWith(MockitoExtension.class)
class AiAccessoryRoutingAndSearchUnitTest {

    @Mock private ChatClient plainChatClient;
    @Mock private PhuKienRepository phuKienRepository;
    @Mock private GioHangRepository gioHangRepository;
    @Mock private ChiTietGioHangRepository chiTietGioHangRepository;
    @Mock private DonHangPhuKienRepository donHangPhuKienRepository;
    @Mock private ChiTietDonHangRepository chiTietDonHangRepository;
    @Mock private PhuongThucVanChuyenRepository phuongThucVanChuyenRepository;
    @Mock private SoDiaChiRepository soDiaChiRepository;
    @Mock private CurrentUserResolver currentUserResolver;
    @Mock private PhienBanXeRepository phienBanXeRepository;
    @Mock private HinhAnhXeRepository hinhAnhXeRepository;
    @Mock private NhatKyTuVanRepository nhatKyTuVanRepository;
    @Mock private YeuCauTuVanRepository yeuCauTuVanRepository;
    @Mock private NguoiDungRepository nguoiDungRepository;
    @Mock private NhatKyHanhViRepository nhatKyHanhViRepository;

    private AccessoryCompatibilityTool compatibilityTool;
    private AccessoryOrderTool accessoryOrderTool;
    private AiQueryRouter aiQueryRouter;
    private AiOrchestratorService orchestratorService;

    private PhuKien tpms;
    private NguoiDung customer;
    private List<PhuKien> catalog;

    @BeforeEach
    void setUp() {
        DanhMucPhuKien safetyCat = new DanhMucPhuKien();
        safetyCat.setId(2L);
        safetyCat.setTenDanhMuc("Camera & Thiết bị an toàn");

        DanhMucPhuKien chargeCat = new DanhMucPhuKien();
        chargeCat.setId(1L);
        chargeCat.setTenDanhMuc("Hệ thống sạc & Năng lượng");

        PhuKien wallbox = PhuKien.builder()
                .danhMucPhuKien(chargeCat)
                .tenPhuKien("Bộ sạc treo tường thông minh Wallbox 22kW")
                .thuongHieu("AutoHub Power")
                .giaBan(BigDecimal.valueOf(24900000))
                .soLuongTon(11)
                .quyCachLapDat("Trạm sạc AC 3 pha công suất 22kW")
                .hinhAnh("https://api.builder.io/wallbox.png")
                .dungChung(true)
                .dangHoatDong(true)
                .build();
        wallbox.setId(1L);

        PhuKien camera = PhuKien.builder()
                .danhMucPhuKien(safetyCat)
                .tenPhuKien("Camera hành trình 4K tích hợp LiDAR AutoHub Eye")
                .thuongHieu("AutoHub Vision")
                .giaBan(BigDecimal.valueOf(8500000))
                .soLuongTon(28)
                .quyCachLapDat("Camera ghi hình 4K Sony Starvis 2")
                .hinhAnh("https://api.builder.io/camera.png")
                .dungChung(true)
                .dangHoatDong(true)
                .build();
        camera.setId(2L);

        tpms = PhuKien.builder()
                .danhMucPhuKien(safetyCat)
                .tenPhuKien("Cảm biến áp suất lốp van trong TPMS Solar")
                .thuongHieu("AutoHub Vision")
                .giaBan(BigDecimal.valueOf(1450000))
                .soLuongTon(39)
                .quyCachLapDat("Màn hình năng lượng mặt trời cảm biến van trong siêu nhạy chống nước IP67")
                .hinhAnh("https://api.builder.io/tpms.png")
                .dungChung(true)
                .dangHoatDong(true)
                .build();
        tpms.setId(9L);

        customer = NguoiDung.builder()
                .hoTen("Trần Đức Nam")
                .email("a@gmail.com")
                .matKhauBam("hash")
                .soDienThoai("0777777777")
                .vaiTro(VaiTroNguoiDung.ROLE_CUSTOMER)
                .build();
        customer.setId(103L);

        PhuongThucVanChuyen standardShip = PhuongThucVanChuyen.builder()
                .maPhuongThuc("STANDARD")
                .tenPhuongThuc("Giao hàng tiêu chuẩn AutoHub Logistics")
                .chiPhi(BigDecimal.ZERO)
                .thoiGianDuKien("1-2 ngày")
                .dangHoatDong(true)
                .build();
        standardShip.setId(1L);

        PhuKien portableBooster = PhuKien.builder()
                .danhMucPhuKien(chargeCat)
                .tenPhuKien("Bộ sạc di động khẩn cấp 3.5kW Portable Booster")
                .thuongHieu("AutoHub Power")
                .giaBan(BigDecimal.valueOf(5200000))
                .soLuongTon(20)
                .quyCachLapDat("Cắm điện 220V Schuko 16A dài 5m màn hình OLED hiển thị công suất")
                .hinhAnh("https://api.builder.io/portable.png")
                .dungChung(true)
                .dangHoatDong(true)
                .build();
        portableBooster.setId(5L);

        catalog = List.of(wallbox, camera, portableBooster, tpms);
        lenient().when(phuKienRepository.findAll()).thenReturn(catalog);
        lenient().when(phuKienRepository.findById(1L)).thenReturn(Optional.of(wallbox));
        lenient().when(phuKienRepository.findById(2L)).thenReturn(Optional.of(camera));
        lenient().when(phuKienRepository.findById(5L)).thenReturn(Optional.of(portableBooster));
        lenient().when(phuKienRepository.findById(9L)).thenReturn(Optional.of(tpms));
        lenient().when(yeuCauTuVanRepository.findAll(any(org.springframework.data.domain.Pageable.class))).thenReturn(Page.empty());
        lenient().when(nguoiDungRepository.findAll(any(org.springframework.data.domain.Pageable.class))).thenReturn(Page.empty());
        lenient().when(phuongThucVanChuyenRepository.findByMaPhuongThucIgnoreCase("STANDARD")).thenReturn(Optional.of(standardShip));
        lenient().when(donHangPhuKienRepository.findByMaDonHang(any())).thenReturn(Optional.empty());
        lenient().when(donHangPhuKienRepository.save(any(DonHangPhuKien.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(chiTietDonHangRepository.save(any(ChiTietDonHang.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(gioHangRepository.save(any(GioHang.class))).thenAnswer(inv -> {
            GioHang g = inv.getArgument(0);
            if (g.getId() == null) g.setId(10L);
            return g;
        });
        lenient().when(chiTietGioHangRepository.findById(any(ChiTietGioHangId.class))).thenReturn(Optional.empty());
        lenient().when(chiTietGioHangRepository.save(any(ChiTietGioHang.class))).thenAnswer(inv -> inv.getArgument(0));

        compatibilityTool = new AccessoryCompatibilityTool(phuKienRepository);
        accessoryOrderTool = new AccessoryOrderTool(
                phuKienRepository,
                gioHangRepository,
                chiTietGioHangRepository,
                donHangPhuKienRepository,
                chiTietDonHangRepository,
                nguoiDungRepository,
                currentUserResolver,
                soDiaChiRepository,
                phuongThucVanChuyenRepository,
                compatibilityTool);
        aiQueryRouter = new AiQueryRouter(plainChatClient, phuKienRepository);

        AccessoryExecutor accessoryExecutor = new AccessoryExecutor(compatibilityTool, accessoryOrderTool);
        CarCatalogExecutor carCatalogExecutor = new CarCatalogExecutor(phienBanXeRepository, hinhAnhXeRepository);
        orchestratorService = new AiOrchestratorService(
                aiQueryRouter,
                List.of(accessoryExecutor, carCatalogExecutor),
                plainChatClient,
                nhatKyTuVanRepository,
                yeuCauTuVanRepository,
                nguoiDungRepository,
                nhatKyHanhViRepository,
                phienBanXeRepository
        );
    }

    @Test
    @DisplayName("Hỏi mua Cảm biến áp suất lốp TPMS Solar phải chọn đúng phụ kiện, không trả xe ô tô hay Wallbox 22kW")
    void accessoryPurchaseQueryRoutesToAccessoryAndReturnsExactItem() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));

        AiChatRequest req = new AiChatRequest();
        req.setPrompt("tôi muốn mua Cảm biến áp suất lốp van trong TPMS Solar");
        req.setContextCarId(1L);
        req.setContextCarName("Tesla Roadster Founders Edition");

        AiChatMessageDto reply = orchestratorService.processUserChat(req);

        assertEquals("ACCESSORY_LIST", reply.getUiBlockType());
        assertNull(reply.getRecommendedVehicle());
        assertNotNull(reply.getRecommendedAccessory());
        assertEquals(9L, reply.getRecommendedAccessory().getAccessoryId());
        assertEquals("Cảm biến áp suất lốp van trong TPMS Solar", reply.getRecommendedAccessory().getName());
        assertEquals("AH-ACC-009", reply.getRecommendedAccessory().getSku());
        assertEquals(1450000L, reply.getRecommendedAccessory().getPrice());
        assertEquals("https://api.builder.io/tpms.png", reply.getRecommendedAccessory().getImageUrl());
        assertFalse(reply.getContent().contains("Tesla Roadster"));
        assertFalse(reply.getContent().contains("Wallbox 22kW"));
    }

    @Test
    @DisplayName("Heuristic router nhận diện đúng phụ kiện từ tên sản phẩm trong DB ngay cả khi không có chữ phụ kiện")
    void heuristicRouterMatchesAccessoryKeywordsAndCatalog() {
        AiRouteDecision tpmsDecision = aiQueryRouter.fallbackHeuristicRouter("tôi muốn mua Cảm biến áp suất lốp van trong TPMS Solar");
        assertEquals(AiIntent.ACCESSORY_COMPATIBILITY, tpmsDecision.intent());

        AiRouteDecision carDecision = aiQueryRouter.fallbackHeuristicRouter("tư vấn xe điện 7 chỗ dưới 2 tỷ");
        assertEquals(AiIntent.CAR_CONSULTATION, carDecision.intent());

        AiRouteDecision plainCarDecision = aiQueryRouter.fallbackHeuristicRouter("tư vấn xe điện 7 chỗ");
        assertEquals(AiIntent.CAR_CONSULTATION, plainCarDecision.intent());
    }

    @Test
    @DisplayName("Tìm từ khóa phụ kiện không tồn tại trong DB không tự rơi về Wallbox 22kW")
    void unknownSpecificAccessoryDoesNotFallbackToWallbox() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));

        AiRouteDecision unknownAccDecision = aiQueryRouter.fallbackHeuristicRouter("tôi muốn mua cánh gió carbon");
        assertEquals(AiIntent.ACCESSORY_COMPATIBILITY, unknownAccDecision.intent());

        AiChatRequest req = new AiChatRequest();
        req.setPrompt("tôi muốn mua cánh gió carbon");
        req.setContextCarId(1L);
        req.setContextCarName("Tesla Roadster Founders Edition");

        AiChatMessageDto reply = orchestratorService.processUserChat(req);

        assertEquals("NONE", reply.getUiBlockType());
        assertNull(reply.getRecommendedVehicle());
        assertNull(reply.getRecommendedAccessory());
    }

    @Test
    @DisplayName("Prompt 'tôi muốn đặt phụ kiện' đi vào luồng chọn sản phẩm và hướng dẫn đặt hàng")
    void genericAccessoryOrderPromptGuidesCustomerWithCatalog() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));

        AiRouteDecision decision = aiQueryRouter.fallbackHeuristicRouter("tôi muốn đặt phụ kiện");
        assertEquals(AiIntent.ACCESSORY_COMPATIBILITY, decision.intent());

        AiChatRequest req = new AiChatRequest();
        req.setPrompt("tôi muốn đặt phụ kiện");

        AiChatMessageDto reply = orchestratorService.processUserChat(req);

        assertEquals("NONE", reply.getUiBlockType());
        assertTrue(reply.getContent().contains("CHỌN PHỤ KIỆN ĐỂ ĐẶT HÀNG"));
        assertTrue(reply.getContent().contains("TPMS Solar"));
    }

    @Test
    @DisplayName("Đặt phụ kiện kèm SĐT + địa chỉ + SEPAY không bị chuyển nhầm sang Lái thử/Cọc xe, trừ tồn kho và trả VietQR")
    void accessoryOrderWithPhoneAndSepayCreatesOrderDecrementsStockAndReturnsVietQr() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));
        when(currentUserResolver.findAuthenticatedUserOrNull()).thenReturn(customer);

        String orderPrompt = "Đặt Cảm biến áp suất lốp van trong TPMS Solar x2, Trần Đức Nam, 0777777777, 123 Lê Lợi, Q.1, TP.HCM, SEPAY";
        AiRouteDecision decision = aiQueryRouter.fallbackHeuristicRouter(orderPrompt);
        assertEquals(AiIntent.ACCESSORY_COMPATIBILITY, decision.intent());

        AiChatRequest req = new AiChatRequest();
        req.setPrompt(orderPrompt);

        AiChatMessageDto pendingReply = orchestratorService.processUserChat(req);

        assertNotNull(pendingReply.getPendingTransaction());
        assertEquals("ACCESSORY_ORDER", pendingReply.getPendingTransaction().getTransactionType());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                pendingReply.getPendingTransaction().getQuestion());
        assertFalse(pendingReply.getContent().contains("![Mã VietQR"));
        assertEquals(39, tpms.getSoLuongTon());
        verify(donHangPhuKienRepository, never()).save(any(DonHangPhuKien.class));

        AiChatRequest confirmReq = AiChatRequest.builder()
                .prompt("Xác nhận")
                .transactionConfirmed(true)
                .pendingTransactionType(pendingReply.getPendingTransaction().getTransactionType())
                .pendingTransactionPrompt(pendingReply.getPendingTransaction().getActionPrompt())
                .build();

        AiChatMessageDto reply = orchestratorService.processUserChat(confirmReq);

        assertNull(reply.getPendingTransaction());
        assertTrue(reply.getContent().contains("ĐẶT HÀNG PHỤ KIỆN THÀNH CÔNG"));
        assertTrue(reply.getContent().contains("AH-ACC-"));
        assertTrue(reply.getContent().contains("![Mã VietQR Thanh Toán SePay](https://qr.sepay.vn/img?"));
        assertEquals(37, tpms.getSoLuongTon());

        ArgumentCaptor<DonHangPhuKien> orderCaptor = ArgumentCaptor.forClass(DonHangPhuKien.class);
        verify(donHangPhuKienRepository).save(orderCaptor.capture());
        DonHangPhuKien savedOrder = orderCaptor.getValue();
        assertEquals(PhuongThucThanhToan.SEPAY, savedOrder.getPhuongThucThanhToan());
        assertEquals(TrangThaiDonHang.PENDING_PAYMENT, savedOrder.getTrangThai());
        assertNotNull(savedOrder.getHanThanhToan());
        assertEquals(0, BigDecimal.valueOf(2900000).compareTo(savedOrder.getTongTien()));
        assertEquals("0777777777", savedOrder.getSoDienThoaiNhan());
        assertEquals("123 Lê Lợi, Q.1, TP.HCM", savedOrder.getDiaChiGiaoHang());
    }

    @Test
    @DisplayName("Đặt phụ kiện bằng COD tạo đơn PENDING không có hạn thanh toán và giữ chuẩn SĐT 10 số")
    void accessoryOrderWithCodCreatesPendingOrderWithoutDeadline() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));
        when(nguoiDungRepository.findBySoDienThoai("0777777777")).thenReturn(Optional.of(customer));

        String orderPrompt = "Đặt Cảm biến áp suất lốp van trong TPMS Solar, Trần Đức Nam, 0777777777, 123 Lê Lợi Q1, COD";
        AiChatRequest req = new AiChatRequest();
        req.setPrompt(orderPrompt);

        AiChatMessageDto pendingReply = orchestratorService.processUserChat(req);
        assertNotNull(pendingReply.getPendingTransaction());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                pendingReply.getPendingTransaction().getQuestion());
        assertEquals(39, tpms.getSoLuongTon());
        verify(donHangPhuKienRepository, never()).save(any(DonHangPhuKien.class));

        AiChatRequest confirmReq = AiChatRequest.builder()
                .prompt("Xác nhận")
                .transactionConfirmed(true)
                .pendingTransactionType(pendingReply.getPendingTransaction().getTransactionType())
                .pendingTransactionPrompt(pendingReply.getPendingTransaction().getActionPrompt())
                .build();

        AiChatMessageDto reply = orchestratorService.processUserChat(confirmReq);

        assertTrue(reply.getContent().contains("ĐẶT HÀNG PHỤ KIỆN THÀNH CÔNG"));
        assertFalse(reply.getContent().contains("![Mã VietQR"));
        assertEquals(38, tpms.getSoLuongTon());

        ArgumentCaptor<DonHangPhuKien> orderCaptor = ArgumentCaptor.forClass(DonHangPhuKien.class);
        verify(donHangPhuKienRepository).save(orderCaptor.capture());
        DonHangPhuKien savedOrder = orderCaptor.getValue();
        assertEquals(PhuongThucThanhToan.COD, savedOrder.getPhuongThucThanhToan());
        assertEquals(TrangThaiDonHang.PENDING, savedOrder.getTrangThai());
        assertNull(savedOrder.getHanThanhToan());
        assertEquals(0, BigDecimal.valueOf(1450000).compareTo(savedOrder.getTongTien()));
    }

    @Test
    @DisplayName("Thêm phụ kiện vào giỏ hàng qua AI lưu giỏ hàng DB và trả thông báo xác nhận")
    void addAccessoryToCartSavesCartAndConfirms() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));
        when(currentUserResolver.findAuthenticatedUserOrNull()).thenReturn(customer);
        when(gioHangRepository.findByNguoiDungId(103L)).thenReturn(Optional.empty());

        AiChatRequest req = new AiChatRequest();
        req.setPrompt("Thêm Cảm biến áp suất lốp van trong TPMS Solar vào giỏ hàng");

        AiChatMessageDto reply = orchestratorService.processUserChat(req);

        assertTrue(reply.getContent().contains("ĐÃ THÊM PHỤ KIỆN VÀO GIỎ HÀNG THÀNH CÔNG"));
        assertEquals("ACCESSORY_LIST", reply.getUiBlockType());
        verify(chiTietGioHangRepository).save(any(ChiTietGioHang.class));
    }

    @Test
    @DisplayName("Kiểm tra thanh toán đơn AH-ACC định tuyến về AccessoryExecutor và xác nhận PAID")
    void checkAccessoryOrderPaymentRoutesCorrectlyAndConfirmsPaid() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));

        DonHangPhuKien paidOrder = DonHangPhuKien.builder()
                .maDonHang("AH-ACC-2026-1943")
                .nguoiDung(customer)
                .hoTenNguoiNhan("Trần Đức Nam")
                .soDienThoaiNhan("0777777777")
                .diaChiGiaoHang("123 Lê Lợi")
                .phuongThucThanhToan(PhuongThucThanhToan.SEPAY)
                .tongTien(BigDecimal.valueOf(950000))
                .trangThai(TrangThaiDonHang.PAID)
                .thoiGianThanhToan(LocalDateTime.now())
                .build();
        when(donHangPhuKienRepository.findByMaDonHang("AH-ACC-2026-1943")).thenReturn(Optional.of(paidOrder));

        String checkPrompt = "Tôi đã chuyển khoản đơn AH-ACC-2026-1943";
        AiRouteDecision decision = aiQueryRouter.fallbackHeuristicRouter(checkPrompt);
        assertEquals(AiIntent.ACCESSORY_COMPATIBILITY, decision.intent());

        AiChatRequest req = new AiChatRequest();
        req.setPrompt(checkPrompt);

        AiChatMessageDto reply = orchestratorService.processUserChat(req);
        assertTrue(reply.getContent().contains("XÁC NHẬN THANH TOÁN ĐƠN PHỤ KIỆN THÀNH CÔNG"));
        assertTrue(reply.getContent().contains("AH-ACC-2026-1943"));
    }

    @Test
    @DisplayName("Hội thoại nhiều lượt: Turn 2 chỉ nhắn 'họ tên, SĐT, địa chỉ, thanh toán bằng chuyển khoản' vẫn tạo đơn đúng sản phẩm Turn 1")
    void multiTurnAccessoryOrderFollowUpWithoutRepeatingProductCreatesSepayOrder() {
        when(currentUserResolver.findAuthenticatedUserOrNull()).thenReturn(customer);

        // Turn 1: Chọn đặt Bộ sạc di động khẩn cấp 3.5kW Portable Booster
        AiChatRequest req1 = new AiChatRequest();
        req1.setPrompt("Đặt hàng ngay Bộ sạc di động khẩn cấp 3.5kW Portable Booster");
        AiChatMessageDto reply1 = orchestratorService.processUserChat(req1);

        assertTrue(reply1.getContent().contains("THÔNG TIN ĐẶT HÀNG PHỤ KIỆN"));
        assertNotNull(reply1.getRecommendedAccessory());
        assertEquals(5L, reply1.getRecommendedAccessory().getAccessoryId());

        // Turn 2: Khách nhắn họ tên + SĐT + "tôi ở ..." + "thanh toán bằng chuyển khoản" (không lặp lại tên sản phẩm)
        AiChatRequest req2 = AiChatRequest.builder()
                .prompt("trần đức nam, 0799014365, tôi ở quảng binhfm thanh toán bằng chuyển khoản")
                .contextAccessoryId(reply1.getRecommendedAccessory().getAccessoryId())
                .contextAccessoryName(reply1.getRecommendedAccessory().getName())
                .awaitingAccessoryOrder(true)
                .build();

        AiRouteDecision decision2 = aiQueryRouter.routeUserPrompt(req2);
        assertEquals(AiIntent.ACCESSORY_COMPATIBILITY, decision2.intent());

        AiChatMessageDto reply2Pending = orchestratorService.processUserChat(req2);

        assertNotNull(reply2Pending.getPendingTransaction());
        assertEquals("ACCESSORY_ORDER", reply2Pending.getPendingTransaction().getTransactionType());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                reply2Pending.getPendingTransaction().getQuestion());
        assertFalse(reply2Pending.getContent().contains("![Mã VietQR"));
        verify(donHangPhuKienRepository, never()).save(any(DonHangPhuKien.class));

        AiChatRequest req2Confirm = AiChatRequest.builder()
                .prompt("Xác nhận")
                .transactionConfirmed(true)
                .pendingTransactionType(reply2Pending.getPendingTransaction().getTransactionType())
                .pendingTransactionPrompt(reply2Pending.getPendingTransaction().getActionPrompt())
                .build();

        AiChatMessageDto reply2 = orchestratorService.processUserChat(req2Confirm);

        assertTrue(reply2.getContent().contains("ĐẶT HÀNG PHỤ KIỆN THÀNH CÔNG"));
        assertTrue(reply2.getContent().contains("Bộ sạc di động khẩn cấp 3.5kW Portable Booster"));
        assertTrue(reply2.getContent().contains("![Mã VietQR Thanh Toán SePay](https://qr.sepay.vn/img?"));

        ArgumentCaptor<DonHangPhuKien> orderCaptor = ArgumentCaptor.forClass(DonHangPhuKien.class);
        verify(donHangPhuKienRepository).save(orderCaptor.capture());
        DonHangPhuKien savedOrder = orderCaptor.getValue();
        assertEquals("trần đức nam", savedOrder.getHoTenNguoiNhan());
        assertEquals("0799014365", savedOrder.getSoDienThoaiNhan());
        assertEquals("quảng binhfm", savedOrder.getDiaChiGiaoHang());
        assertEquals(PhuongThucThanhToan.SEPAY, savedOrder.getPhuongThucThanhToan());
        assertEquals(TrangThaiDonHang.PENDING_PAYMENT, savedOrder.getTrangThai());
        assertEquals(0, BigDecimal.valueOf(5200000).compareTo(savedOrder.getTongTien()));

        // Turn 3: Khách xác nhận "Tôi đã chuyển khoản" dựa theo ngữ cảnh mã đơn vừa tạo
        DonHangPhuKien paidOrder = DonHangPhuKien.builder()
                .maDonHang("AH-ACC-2026-9999")
                .nguoiDung(customer)
                .hoTenNguoiNhan("trần đức nam")
                .soDienThoaiNhan("0799014365")
                .diaChiGiaoHang("quảng binhfm")
                .phuongThucThanhToan(PhuongThucThanhToan.SEPAY)
                .tongTien(BigDecimal.valueOf(5200000))
                .trangThai(TrangThaiDonHang.PAID)
                .thoiGianThanhToan(LocalDateTime.now())
                .build();
        when(donHangPhuKienRepository.findByMaDonHang("AH-ACC-2026-9999")).thenReturn(Optional.of(paidOrder));

        AiChatRequest req3 = AiChatRequest.builder()
                .prompt("Tôi đã chuyển khoản")
                .contextAccessoryOrderCode("AH-ACC-2026-9999")
                .build();
        AiChatMessageDto reply3 = orchestratorService.processUserChat(req3);
        assertTrue(reply3.getContent().contains("XÁC NHẬN THANH TOÁN ĐƠN PHỤ KIỆN THÀNH CÔNG"));
        assertTrue(reply3.getContent().contains("AH-ACC-2026-9999"));
    }

    @Test
    @DisplayName("Hủy giao dịch ở bước xác nhận dừng đặt hàng ngay, không lưu DB và không hiển thị QR")
    void explicitCancelStopsAccessoryOrderWithoutDbWriteOrQr() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));
        when(currentUserResolver.findAuthenticatedUserOrNull()).thenReturn(customer);

        AiChatRequest pendingReq = AiChatRequest.builder()
                .prompt("Đặt Cảm biến áp suất lốp van trong TPMS Solar x1, Trần Đức Nam, 0777777777, 123 Lê Lợi Q1, SEPAY")
                .build();
        AiChatMessageDto pendingReply = orchestratorService.processUserChat(pendingReq);
        assertNotNull(pendingReply.getPendingTransaction());

        AiChatRequest cancelReq = AiChatRequest.builder()
                .prompt("Hủy")
                .transactionCancelled(true)
                .pendingTransactionType(pendingReply.getPendingTransaction().getTransactionType())
                .build();
        AiChatMessageDto cancelReply = orchestratorService.processUserChat(cancelReq);

        assertNull(cancelReply.getPendingTransaction());
        assertTrue(cancelReply.getContent().contains("đã được hủy"));
        assertFalse(cancelReply.getContent().contains("![Mã VietQR"));
        assertEquals(39, tpms.getSoLuongTon());
        verify(donHangPhuKienRepository, never()).save(any(DonHangPhuKien.class));
    }

    @Test
    @DisplayName("Kiểm tra đơn phụ kiện chưa thanh toán không lộ QR trước xác nhận, chỉ trả QR khi đã xác nhận")
    void unpaidAccessoryPaymentCheckRequiresConfirmationBeforeQr() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));

        DonHangPhuKien unpaidOrder = DonHangPhuKien.builder()
                .maDonHang("AH-ACC-2026-8888")
                .nguoiDung(customer)
                .hoTenNguoiNhan("Trần Đức Nam")
                .soDienThoaiNhan("0777777777")
                .diaChiGiaoHang("123 Lê Lợi")
                .phuongThucThanhToan(PhuongThucThanhToan.SEPAY)
                .tongTien(BigDecimal.valueOf(1450000))
                .trangThai(TrangThaiDonHang.PENDING_PAYMENT)
                .hanThanhToan(LocalDateTime.now().plusMinutes(10))
                .build();
        when(donHangPhuKienRepository.findByMaDonHang("AH-ACC-2026-8888")).thenReturn(Optional.of(unpaidOrder));

        AiChatRequest unconfirmedCheck = AiChatRequest.builder()
                .prompt("Kiểm tra thanh toán đơn AH-ACC-2026-8888")
                .build();
        AiChatMessageDto pendingReply = orchestratorService.processUserChat(unconfirmedCheck);

        assertNotNull(pendingReply.getPendingTransaction());
        assertEquals("ACCESSORY_PAYMENT_QR", pendingReply.getPendingTransaction().getTransactionType());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                pendingReply.getPendingTransaction().getQuestion());
        assertFalse(pendingReply.getContent().contains("![Mã VietQR"));

        AiChatRequest confirmedCheck = AiChatRequest.builder()
                .prompt("Xác nhận")
                .transactionConfirmed(true)
                .pendingTransactionType("ACCESSORY_PAYMENT_QR")
                .pendingTransactionPrompt("Kiểm tra thanh toán đơn AH-ACC-2026-8888")
                .build();
        AiChatMessageDto confirmedReply = orchestratorService.processUserChat(confirmedCheck);

        assertNull(confirmedReply.getPendingTransaction());
        assertTrue(confirmedReply.getContent().contains("![Mã VietQR"));
    }

    @Test
    @DisplayName("AI Đặt cọc và AI Lái thử yêu cầu xác nhận trước khi tạo phiếu cọc, lộ QR hoặc tạo lịch hẹn")
    void depositAndTestDriveExecutorsRequireConfirmationBeforeExecutionAndQr() {
        VectorStore vectorStore = mock(VectorStore.class);
        CreateCarDepositTool createCarDepositTool = mock(CreateCarDepositTool.class);
        CheckDepositPaymentTool checkDepositPaymentTool = mock(CheckDepositPaymentTool.class);
        BookTestDriveTool bookTestDriveTool = mock(BookTestDriveTool.class);

        DepositPolicyExecutor depositExecutor = new DepositPolicyExecutor(
                vectorStore, createCarDepositTool, checkDepositPaymentTool);
        TestDriveBookingExecutor testDriveExecutor = new TestDriveBookingExecutor(
                phienBanXeRepository, bookTestDriveTool);

        AiRouteDecision depositDecision = new AiRouteDecision(
                AiIntent.DEPOSIT_POLICY_72H, "AutoHub GT-e", null, null, null, null, null, "Đặt cọc giữ xe AutoHub GT-e", "DEFAULT", 0.99);

        var unconfirmedDeposit = depositExecutor.execute(depositDecision, AiChatRequest.builder()
                .prompt("Đặt cọc giữ xe AutoHub GT-e ngay bây giờ")
                .build());
        assertNotNull(unconfirmedDeposit.getPendingTransaction());
        assertEquals("CAR_DEPOSIT", unconfirmedDeposit.getPendingTransaction().getTransactionType());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                unconfirmedDeposit.getPendingTransaction().getQuestion());
        assertFalse(unconfirmedDeposit.getAiAnswerText().contains("![Mã VietQR"));
        verify(createCarDepositTool, never()).createCarDeposit(any(), any(), any(), any());

        when(createCarDepositTool.createCarDeposit(any(), any(), any(), any())).thenReturn(
                DepositActionResult.builder()
                        .success(true)
                        .maPhieuCoc("#DEP-123456")
                        .tenXe("AutoHub GT-e")
                        .showroom("Showroom Flagship")
                        .soTienCoc("20.000.000 VNĐ")
                        .hanThanhToan("23:00 hôm nay")
                        .vietQrUrl("https://img.vietqr.io/image/bidv-123.png")
                        .message("OK")
                        .build()
        );
        var confirmedDeposit = depositExecutor.execute(depositDecision, AiChatRequest.builder()
                .prompt("Đặt cọc giữ xe AutoHub GT-e")
                .transactionConfirmed(true)
                .build());
        assertNull(confirmedDeposit.getPendingTransaction());
        assertTrue(confirmedDeposit.getAiAnswerText().contains("![Mã VietQR"));
        verify(createCarDepositTool).createCarDeposit(any(), any(), any(), any());

        AiRouteDecision testDriveDecision = new AiRouteDecision(
                AiIntent.BOOK_TEST_DRIVE, "AutoHub GT-e", null, null, null, null, null, "Đăng ký lái thử", "DEFAULT", 0.99);

        var unconfirmedBooking = testDriveExecutor.execute(testDriveDecision, AiChatRequest.builder()
                .prompt("Trần Đức Nam, 0912345678, Showroom Quận 7 ngày mai")
                .build());
        assertNotNull(unconfirmedBooking.getPendingTransaction());
        assertEquals("TEST_DRIVE", unconfirmedBooking.getPendingTransaction().getTransactionType());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                unconfirmedBooking.getPendingTransaction().getQuestion());
        verify(bookTestDriveTool, never()).bookTestDrive(any(), any(), any(), any(), any(), any());

        when(bookTestDriveTool.bookTestDrive(any(), any(), any(), any(), any(), any())).thenReturn(
                BookTestDriveTool.BookingResult.builder()
                        .success(true)
                        .bookingId(8899L)
                        .tenKhachHang("Trần Đức Nam")
                        .soDienThoai("0912345678")
                        .tenXe("AutoHub GT-e")
                        .tenShowroom("Showroom Flagship Quận 7")
                        .diaChiShowroom("Quận 7, TP.HCM")
                        .thoiGianHen("09:00 ngày mai")
                        .trangThai("CONFIRMED")
                        .message("OK")
                        .build()
        );
        var confirmedBooking = testDriveExecutor.execute(testDriveDecision, AiChatRequest.builder()
                .prompt("Trần Đức Nam, 0912345678, Showroom Quận 7 ngày mai")
                .transactionConfirmed(true)
                .build());
        assertNull(confirmedBooking.getPendingTransaction());
        assertTrue(confirmedBooking.getAiAnswerText().contains("ĐĂNG KÝ LỊCH HẸN LÁI THỬ THÀNH CÔNG"));
        verify(bookTestDriveTool).bookTestDrive(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("AI Mua xe yêu cầu xác nhận trước khi mở khóa chức năng đặt lịch hẹn lái xe")
    void aiCarPurchaseRequiresConfirmationBeforeUnlockingTestDrive() {
        when(plainChatClient.prompt()).thenThrow(new RuntimeException("Offline test LLM fallback"));

        DongXe dongXe = new DongXe();
        dongXe.setId(1L);
        dongXe.setTenDongXe("AutoHub GT-e");
        dongXe.setPhanKhuc("Luxury EV");

        PhienBanXe variant = new PhienBanXe();
        variant.setId(7L);
        variant.setDongXe(dongXe);
        variant.setTenPhienBan("AutoHub GT-e Grand Touring");
        variant.setGiaNiemYet(BigDecimal.valueOf(2890000000L));
        variant.setMucTienCoc(BigDecimal.valueOf(20000000L));
        variant.setLoaiNhienLieu("Thuần điện");
        variant.setDangHoatDong(true);
        variant.setDeleted(false);

        when(phienBanXeRepository.findAllActiveWithModelAndBrand()).thenReturn(List.of(variant));

        AiChatRequest buyReq = AiChatRequest.builder()
                .prompt("Tôi muốn mua xe AutoHub GT-e")
                .build();
        AiChatMessageDto pendingReply = orchestratorService.processUserChat(buyReq);

        assertNotNull(pendingReply.getPendingTransaction());
        assertEquals("CAR_PURCHASE", pendingReply.getPendingTransaction().getTransactionType());
        assertEquals("Bạn có chắc chắn muốn xác nhận giao dịch này không?",
                pendingReply.getPendingTransaction().getQuestion());
        assertNull(pendingReply.getRecommendedVehicle());

        AiChatRequest confirmBuyReq = AiChatRequest.builder()
                .prompt("Xác nhận")
                .transactionConfirmed(true)
                .pendingTransactionType("CAR_PURCHASE")
                .pendingTransactionPrompt(pendingReply.getPendingTransaction().getActionPrompt())
                .build();
        AiChatMessageDto confirmedReply = orchestratorService.processUserChat(confirmBuyReq);

        assertNull(confirmedReply.getPendingTransaction());
        assertNotNull(confirmedReply.getRecommendedVehicle());
        assertTrue(confirmedReply.getContent().contains("XÁC NHẬN GIAO DỊCH MUA XE THÀNH CÔNG"));
        assertTrue(confirmedReply.getSuggestedPrompts().stream()
                .anyMatch(p -> p.contains("Đặt lịch hẹn lái xe")));

        AiRouteDecision tdDecision = aiQueryRouter.fallbackHeuristicRouter("Đặt lịch hẹn lái xe AutoHub GT-e");
        assertEquals(AiIntent.BOOK_TEST_DRIVE, tdDecision.intent());
    }
}

