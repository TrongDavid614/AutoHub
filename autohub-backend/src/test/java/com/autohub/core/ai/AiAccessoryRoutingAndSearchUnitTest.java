package com.autohub.core.ai;

import com.autohub.core.accessory.entity.DanhMucPhuKien;
import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.repository.PhuKienRepository;
import com.autohub.core.ai.dto.AiChatMessageDto;
import com.autohub.core.ai.dto.AiChatRequest;
import com.autohub.core.ai.dto.AiRouteDecision;
import com.autohub.core.ai.dto.AiRouteDecision.AiIntent;
import com.autohub.core.ai.executor.AccessoryExecutor;
import com.autohub.core.ai.executor.CarCatalogExecutor;
import com.autohub.core.ai.router.AiQueryRouter;
import com.autohub.core.ai.service.AiOrchestratorService;
import com.autohub.core.ai.tools.AccessoryCompatibilityTool;
import com.autohub.core.car.repository.HinhAnhXeRepository;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.engagement.repository.NhatKyTuVanRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.core.user.repository.NhatKyHanhViRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.data.domain.Page;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiAccessoryRoutingAndSearchUnitTest {

    @Mock private ChatClient plainChatClient;
    @Mock private PhuKienRepository phuKienRepository;
    @Mock private PhienBanXeRepository phienBanXeRepository;
    @Mock private HinhAnhXeRepository hinhAnhXeRepository;
    @Mock private NhatKyTuVanRepository nhatKyTuVanRepository;
    @Mock private YeuCauTuVanRepository yeuCauTuVanRepository;
    @Mock private NguoiDungRepository nguoiDungRepository;
    @Mock private NhatKyHanhViRepository nhatKyHanhViRepository;

    private AccessoryCompatibilityTool compatibilityTool;
    private AiQueryRouter aiQueryRouter;
    private AiOrchestratorService orchestratorService;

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

        PhuKien tpms = PhuKien.builder()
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

        catalog = List.of(wallbox, camera, tpms);
        lenient().when(phuKienRepository.findAll()).thenReturn(catalog);
        lenient().when(yeuCauTuVanRepository.findAll(any(org.springframework.data.domain.Pageable.class))).thenReturn(Page.empty());
        lenient().when(nguoiDungRepository.findAll(any(org.springframework.data.domain.Pageable.class))).thenReturn(Page.empty());

        compatibilityTool = new AccessoryCompatibilityTool(phuKienRepository);
        aiQueryRouter = new AiQueryRouter(plainChatClient, phuKienRepository);

        AccessoryExecutor accessoryExecutor = new AccessoryExecutor(compatibilityTool);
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
}

