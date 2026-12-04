package com.autohub.modules.customer;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.exception.AppException;
import com.autohub.common.security.CurrentUserResolver;
import com.autohub.core.ai.tools.BookTestDriveTool;
import com.autohub.core.car.entity.DongXe;
import com.autohub.core.car.entity.MauSac;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.repository.HinhAnhXeRepository;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.car.service.CarInventoryProvisioningService;
import com.autohub.core.deposit.entity.PhieuDatCoc;
import com.autohub.core.deposit.repository.PhieuDatCocRepository;
import com.autohub.core.deposit.repository.YeuCauHoanCocRepository;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.engagement.service.TestDriveBookingService;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.TonKhoXe;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.showroom.repository.TonKhoXeRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.customer.controller.CustomerDepositController;
import com.autohub.modules.customer.controller.CustomerDepositController.CreateDepositRequestDto;
import com.autohub.modules.customer.controller.CustomerEngagementController;
import com.autohub.modules.customer.controller.CustomerEngagementController.BookTestDriveDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CustomerValidationAndSecurityUnitTest {

    @Mock
    private LichHenLaiThuRepository lichHenLaiThuRepository;
    @Mock
    private YeuCauTuVanRepository yeuCauTuVanRepository;
    @Mock
    private CurrentUserResolver currentUserResolver;
    @Mock
    private PhienBanXeRepository phienBanXeRepository;
    @Mock
    private ShowroomRepository showroomRepository;
    @Mock
    private HinhAnhXeRepository hinhAnhXeRepository;
    @Mock
    private XeDemoRepository xeDemoRepository;

    @Mock
    private PhieuDatCocRepository depositRepository;
    @Mock
    private TonKhoXeRepository tonKhoXeRepository;
    @Mock
    private YeuCauHoanCocRepository yeuCauHoanCocRepository;
    @Mock
    private CarInventoryProvisioningService carInventoryProvisioningService;

    @Mock
    private NguoiDungRepository nguoiDungRepository;

    private TestDriveBookingService testDriveBookingService;

    private CustomerEngagementController engagementController;

    @InjectMocks
    private CustomerDepositController depositController;

    private BookTestDriveTool bookTestDriveTool;

    @BeforeEach
    void setUpTestDriveDependencies() {
        testDriveBookingService = new TestDriveBookingService(
                lichHenLaiThuRepository,
                showroomRepository,
                xeDemoRepository
        );
        engagementController = new CustomerEngagementController(
                lichHenLaiThuRepository,
                yeuCauTuVanRepository,
                currentUserResolver,
                phienBanXeRepository,
                showroomRepository,
                hinhAnhXeRepository,
                xeDemoRepository,
                testDriveBookingService
        );
        bookTestDriveTool = new BookTestDriveTool(
                lichHenLaiThuRepository,
                phienBanXeRepository,
                showroomRepository,
                nguoiDungRepository,
                currentUserResolver,
                testDriveBookingService
        );
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private NguoiDung sampleCustomer() {
        NguoiDung u = NguoiDung.builder()
                .hoTen("Lê Hoàng Long")
                .email("long@autohub.vn")
                .soDienThoai("0911333444")
                .vaiTro(VaiTroNguoiDung.ROLE_CUSTOMER)
                .build();
        u.setId(12L);
        return u;
    }

    private Showroom sampleShowroom() {
        Showroom sr = Showroom.builder()
                .tenShowroom("Showroom Flagship Q7")
                .diaChi("Q7, TP.HCM")
                .gioMoCua(LocalTime.of(8, 0))
                .gioDongCua(LocalTime.of(18, 0))
                .dangHoatDong(true)
                .build();
        sr.setId(1L);
        return sr;
    }

    private PhienBanXe sampleVariant() {
        DongXe dx = DongXe.builder().tenDongXe("AutoHub GT-e").build();
        dx.setId(1L);
        PhienBanXe pb = PhienBanXe.builder()
                .tenPhienBan("GT-e Performance")
                .dongXe(dx)
                .giaNiemYet(BigDecimal.valueOf(2490000000L))
                .dangHoatDong(true)
                .build();
        pb.setId(1L);
        return pb;
    }

    @Test
    @DisplayName("Từ chối đặt lịch lái thử ngoài giờ mở cửa showroom (23:30)")
    void rejectTestDriveOutsideShowroomHours() {
        NguoiDung customer = sampleCustomer();
        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer);
        when(phienBanXeRepository.findById(1L)).thenReturn(Optional.of(sampleVariant()));
        when(showroomRepository.findById(1L)).thenReturn(Optional.of(sampleShowroom()));

        String futureNight = LocalDate.now().plusDays(3) + "T23:30:00";
        BookTestDriveDto req = new BookTestDriveDto();
        req.setPhienBanId(1L);
        req.setShowroomId(1L);
        req.setHoTenKhach("Lê Hoàng Long");
        req.setSoDienThoaiKhach("0911333444");
        req.setThoiGianHen(futureNight);
        req.setCamKetGplx(true);

        ResponseEntity<ApiResponse<Map<String, Object>>> res = engagementController.bookTestDrive(req);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertNotNull(res.getBody());
        assertFalse(res.getBody().isSuccess());
        assertTrue(res.getBody().getMessage().contains("08:00 - 18:00"));
    }

    @Test
    @DisplayName("Cho phép đặt lịch lái thử hợp lệ trong giờ mở cửa showroom")
    void allowTestDriveInsideShowroomHours() {
        NguoiDung customer = sampleCustomer();
        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer);
        when(lichHenLaiThuRepository.findByNguoiDungId(12L)).thenReturn(Collections.emptyList());
        when(phienBanXeRepository.findById(1L)).thenReturn(Optional.of(sampleVariant()));
        when(showroomRepository.findById(1L)).thenReturn(Optional.of(sampleShowroom()));
        when(lichHenLaiThuRepository.findByThoiGianHenBetweenAndTrangThaiIn(any(), any(), anyCollection()))
                .thenReturn(Collections.emptyList());
        when(xeDemoRepository.findByShowroomIdOrderByIdDesc(1L)).thenReturn(Collections.emptyList());
        when(lichHenLaiThuRepository.save(any(LichHenLaiThu.class))).thenAnswer(inv -> {
            LichHenLaiThu lh = inv.getArgument(0);
            lh.setId(101L);
            return lh;
        });

        String futureMorning = LocalDate.now().plusDays(3) + "T09:00:00";
        BookTestDriveDto req = new BookTestDriveDto();
        req.setPhienBanId(1L);
        req.setShowroomId(1L);
        req.setHoTenKhach("Lê Hoàng Long");
        req.setSoDienThoaiKhach("0911333444");
        req.setThoiGianHen(futureMorning);
        req.setCamKetGplx(true);

        ResponseEntity<ApiResponse<Map<String, Object>>> res = engagementController.bookTestDrive(req);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        assertTrue(res.getBody().isSuccess());
    }

    @Test
    @DisplayName("Từ chối khi 1 người đặt lịch giao/trùng thời gian với lịch CONFIRMED đã có trước đó")
    void rejectOverlappingTestDriveForSameUser() {
        NguoiDung customer = sampleCustomer();
        Showroom sr1 = sampleShowroom();
        PhienBanXe pb1 = sampleVariant();
        LocalDate targetDate = LocalDate.now().plusDays(3);

        LichHenLaiThu existingConfirmed = LichHenLaiThu.builder()
                .nguoiDung(customer)
                .phienBanXe(pb1)
                .showroom(sr1)
                .thoiGianHen(targetDate.atTime(9, 0))
                .thoiLuongPhut(60)
                .trangThai(TrangThaiLichHen.CONFIRMED)
                .build();
        existingConfirmed.setId(88L);

        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer);
        when(lichHenLaiThuRepository.findByNguoiDungId(12L)).thenReturn(List.of(existingConfirmed));
        when(phienBanXeRepository.findById(1L)).thenReturn(Optional.of(pb1));
        when(showroomRepository.findById(1L)).thenReturn(Optional.of(sr1));

        // 09:30 overlaps with 09:00 - 10:00
        BookTestDriveDto req = new BookTestDriveDto();
        req.setPhienBanId(1L);
        req.setShowroomId(1L);
        req.setHoTenKhach("Lê Hoàng Long");
        req.setSoDienThoaiKhach("0911333444");
        req.setThoiGianHen(targetDate + "T09:30:00");
        req.setCamKetGplx(true);

        ResponseEntity<ApiResponse<Map<String, Object>>> res = engagementController.bookTestDrive(req);

        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertNotNull(res.getBody());
        assertFalse(res.getBody().isSuccess());
        assertTrue(res.getBody().getMessage().contains("trùng hoặc giao thời gian"));
    }

    @Test
    @DisplayName("Giới hạn slot theo số lượng XeDemo khả dụng tại từng Showroom và cho phép đặt ở Showroom khác")
    void enforceShowroomScopedDemoCapacity() {
        NguoiDung customer2 = NguoiDung.builder()
                .hoTen("Trần Minh B")
                .email("b@autohub.vn")
                .soDienThoai("0988777666")
                .vaiTro(VaiTroNguoiDung.ROLE_CUSTOMER)
                .build();
        customer2.setId(22L);

        NguoiDung customer1 = sampleCustomer();
        Showroom sr1 = sampleShowroom();
        Showroom sr2 = Showroom.builder()
                .tenShowroom("Showroom Hà Nội")
                .diaChi("Mỹ Đình, Hà Nội")
                .gioMoCua(LocalTime.of(8, 0))
                .gioDongCua(LocalTime.of(18, 0))
                .dangHoatDong(true)
                .build();
        sr2.setId(2L);

        PhienBanXe pb1 = sampleVariant();
        XeDemo sr1Demo = XeDemo.builder()
                .showroom(sr1)
                .phienBanXe(pb1)
                .bienSo("51K-111.11")
                .trangThai(TrangThaiXeDemo.SAN_SANG)
                .dangHoatDong(true)
                .build();
        sr1Demo.setId(1L);

        LocalDate targetDate = LocalDate.now().plusDays(4);
        LichHenLaiThu bookingAtSr1 = LichHenLaiThu.builder()
                .nguoiDung(customer1)
                .phienBanXe(pb1)
                .showroom(sr1)
                .thoiGianHen(targetDate.atTime(10, 0))
                .thoiLuongPhut(60)
                .soDienThoaiKhach("0911333444")
                .trangThai(TrangThaiLichHen.CONFIRMED)
                .build();
        bookingAtSr1.setId(77L);

        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer2);
        when(lichHenLaiThuRepository.findByNguoiDungId(22L)).thenReturn(Collections.emptyList());
        when(phienBanXeRepository.findById(1L)).thenReturn(Optional.of(pb1));
        when(showroomRepository.findById(1L)).thenReturn(Optional.of(sr1));
        when(showroomRepository.findById(2L)).thenReturn(Optional.of(sr2));
        when(lichHenLaiThuRepository.findByThoiGianHenBetweenAndTrangThaiIn(any(), any(), anyCollection()))
                .thenReturn(List.of(bookingAtSr1));
        when(xeDemoRepository.findByShowroomIdOrderByIdDesc(1L)).thenReturn(List.of(sr1Demo));
        when(xeDemoRepository.findByShowroomIdOrderByIdDesc(2L)).thenReturn(Collections.emptyList());
        when(lichHenLaiThuRepository.save(any(LichHenLaiThu.class))).thenAnswer(inv -> {
            LichHenLaiThu lh = inv.getArgument(0);
            lh.setId(202L);
            return lh;
        });

        // Showroom 1 only has 1 demo car and already has 1 booking -> reject
        BookTestDriveDto reqSr1 = new BookTestDriveDto();
        reqSr1.setPhienBanId(1L);
        reqSr1.setShowroomId(1L);
        reqSr1.setHoTenKhach("Trần Minh B");
        reqSr1.setSoDienThoaiKhach("0988777666");
        reqSr1.setThoiGianHen(targetDate + "T10:00:00");
        reqSr1.setCamKetGplx(true);

        ResponseEntity<ApiResponse<Map<String, Object>>> resSr1 = engagementController.bookTestDrive(reqSr1);
        assertEquals(HttpStatus.BAD_REQUEST, resSr1.getStatusCode());
        assertFalse(resSr1.getBody().isSuccess());
        assertTrue(resSr1.getBody().getMessage().contains("đã kín suất"));

        // Showroom 2 at the same time is independent -> allow
        BookTestDriveDto reqSr2 = new BookTestDriveDto();
        reqSr2.setPhienBanId(1L);
        reqSr2.setShowroomId(2L);
        reqSr2.setHoTenKhach("Trần Minh B");
        reqSr2.setSoDienThoaiKhach("0988777666");
        reqSr2.setThoiGianHen(targetDate + "T10:00:00");
        reqSr2.setCamKetGplx(true);

        ResponseEntity<ApiResponse<Map<String, Object>>> resSr2 = engagementController.bookTestDrive(reqSr2);
        assertEquals(HttpStatus.OK, resSr2.getStatusCode());
        assertTrue(resSr2.getBody().isSuccess());
    }

    @Test
    @DisplayName("BookTestDriveTool từ chối đặt lịch ngoài giờ hoạt động showroom")
    void rejectAiToolTestDriveOutsideHours() {
        when(phienBanXeRepository.findAll()).thenReturn(List.of(sampleVariant()));
        when(showroomRepository.findAll()).thenReturn(List.of(sampleShowroom()));
        when(currentUserResolver.findAuthenticatedUserOrNull()).thenReturn(sampleCustomer());

        String futureNight = LocalDate.now().plusDays(3) + "T23:30";
        BookTestDriveTool.BookingResult result = bookTestDriveTool.bookTestDrive(
                "Lê Hoàng Long",
                "0911333444",
                "GT-e",
                "Flagship Q7",
                futureNight,
                "Test ngoài giờ"
        );

        assertFalse(result.isSuccess());
        assertTrue(result.getMessage().contains("08:00 - 18:00"));
    }

    @Test
    @DisplayName("BookTestDriveTool không cho phép vượt rào 24h hoặc ghi đè lịch PENDING")
    void rejectAiToolTestDriveUnder24Hours() {
        when(phienBanXeRepository.findAll()).thenReturn(List.of(sampleVariant()));
        when(showroomRepository.findAll()).thenReturn(List.of(sampleShowroom()));
        when(currentUserResolver.findAuthenticatedUserOrNull()).thenReturn(sampleCustomer());

        LocalDateTime tomorrow0900 = LocalDate.now().plusDays(1).atTime(9, 0);
        if (tomorrow0900.isBefore(LocalDateTime.now().plusHours(24))) {
            BookTestDriveTool.BookingResult result = bookTestDriveTool.bookTestDrive(
                    "Lê Hoàng Long",
                    "0911333444",
                    "GT-e",
                    "Flagship Q7",
                    tomorrow0900.toString(),
                    "Test dưới 24h"
            );
            assertFalse(result.isSuccess());
            assertTrue(result.getMessage().contains("24 giờ"));
        } else {
            // Even if current time is early morning so tomorrow 09:00 is >= 24h, test today 10:00
            LocalDateTime today1000 = LocalDate.now().atTime(10, 0);
            BookTestDriveTool.BookingResult result = bookTestDriveTool.bookTestDrive(
                    "Lê Hoàng Long",
                    "0911333444",
                    "GT-e",
                    "Flagship Q7",
                    today1000.toString(),
                    "Test dưới 24h"
            );
            assertFalse(result.isSuccess());
            assertTrue(result.getMessage().contains("24 giờ"));
        }
    }

    @Test
    @DisplayName("Từ chối tạo phiếu cọc với HTTP 400 khi CCCD rỗng hoặc sai 12 chữ số")
    void rejectInvalidOrBlankCccdOnDeposit() {
        NguoiDung customer = sampleCustomer();
        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer);

        CreateDepositRequestDto shortCccdReq = new CreateDepositRequestDto();
        shortCccdReq.setPhienBanId(1L);
        shortCccdReq.setSoCCCD("12345");

        ResponseEntity<ApiResponse<Map<String, Object>>> resShort = depositController.createDeposit(shortCccdReq);
        assertEquals(HttpStatus.BAD_REQUEST, resShort.getStatusCode());
        assertNotNull(resShort.getBody());
        assertFalse(resShort.getBody().isSuccess());
        assertTrue(resShort.getBody().getMessage().contains("12 chữ số"));

        CreateDepositRequestDto blankCccdReq = new CreateDepositRequestDto();
        blankCccdReq.setPhienBanId(1L);
        blankCccdReq.setSoCCCD("   ");

        ResponseEntity<ApiResponse<Map<String, Object>>> resBlank = depositController.createDeposit(blankCccdReq);
        assertEquals(HttpStatus.BAD_REQUEST, resBlank.getStatusCode());
        assertNotNull(resBlank.getBody());
        assertFalse(resBlank.getBody().isSuccess());
    }

    @Test
    @DisplayName("Tạo phiếu cọc thành công khi CCCD hợp lệ đủ 12 chữ số")
    void allowValid12DigitCccdOnDeposit() {
        NguoiDung customer = sampleCustomer();
        PhienBanXe pb = sampleVariant();
        Showroom sr = sampleShowroom();
        MauSac ms = MauSac.builder().tenMau("Xanh Cyan").maHex("#0EA5E9").build();
        ms.setId(1L);
        TonKhoXe tk = TonKhoXe.builder().phienBanXe(pb).showroom(sr).mauSac(ms).soLuongKhaDung(2).soLuongDangGiuCho(0).build();
        tk.setId(1L);

        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer);
        when(tonKhoXeRepository.findById(1L)).thenReturn(Optional.of(tk));
        when(depositRepository.save(any(PhieuDatCoc.class))).thenAnswer(inv -> {
            PhieuDatCoc pdc = inv.getArgument(0);
            pdc.setId(55L);
            return pdc;
        });

        CreateDepositRequestDto validReq = new CreateDepositRequestDto();
        validReq.setTonKhoId(1L);
        validReq.setSoCCCD("079204001234");
        validReq.setSoTienCoc(BigDecimal.valueOf(20000000));

        ResponseEntity<ApiResponse<Map<String, Object>>> res = depositController.createDeposit(validReq);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        assertTrue(res.getBody().isSuccess());
        assertEquals("079204001234", res.getBody().getData().get("identityCardNumber"));
    }

    @Test
    @DisplayName("Đặt cọc theo phienBanId luôn giữ đúng mẫu xe (không fallback sang xe đầu tiên trong kho)")
    void depositByVariantResolvesExactCarInsteadOfGenericFallback() {
        NguoiDung customer = sampleCustomer();
        DongXe hondaCrv = DongXe.builder().tenDongXe("Honda CR-V").build();
        hondaCrv.setId(12L);
        PhienBanXe hybridVariant = PhienBanXe.builder()
                .dongXe(hondaCrv)
                .tenPhienBan("e:HEV RS Hybrid")
                .giaNiemYet(BigDecimal.valueOf(1259000000L))
                .mucTienCoc(BigDecimal.valueOf(10000000L))
                .build();
        hybridVariant.setId(17L);

        Showroom sr = sampleShowroom();
        MauSac color = MauSac.builder().tenMau("Xanh Riviera").maHex("#0284C7").build();
        color.setId(1L);
        TonKhoXe provisionedStock = TonKhoXe.builder()
                .phienBanXe(hybridVariant)
                .showroom(sr)
                .mauSac(color)
                .soLuongKhaDung(3)
                .soLuongDangGiuCho(0)
                .build();
        provisionedStock.setId(99L);

        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(customer);
        when(phienBanXeRepository.findById(17L)).thenReturn(Optional.of(hybridVariant));
        when(carInventoryProvisioningService.resolveOrProvisionStock(hybridVariant, "Quận 7", "Xanh Riviera"))
                .thenReturn(provisionedStock);
        when(depositRepository.save(any(PhieuDatCoc.class))).thenAnswer(inv -> {
            PhieuDatCoc pdc = inv.getArgument(0);
            pdc.setId(154783L);
            return pdc;
        });

        CreateDepositRequestDto req = new CreateDepositRequestDto();
        req.setPhienBanId(17L);
        req.setShowroom("Quận 7");
        req.setMauSac("Xanh Riviera");
        req.setSoCCCD("052205011255");
        req.setSoTienCoc(BigDecimal.valueOf(10000000L));

        ResponseEntity<ApiResponse<Map<String, Object>>> res = depositController.createDeposit(req);
        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertNotNull(res.getBody());
        assertEquals("Honda CR-V", res.getBody().getData().get("carModelName"));
        assertEquals("e:HEV RS Hybrid", res.getBody().getData().get("carVariant"));
        assertEquals("Xanh Riviera", res.getBody().getData().get("exteriorColor"));
    }

    @Test
    @DisplayName("Từ chối tạo phiếu cọc nếu không truyền phienBanId và tonKhoId")
    void rejectDepositWhenMissingCarIdentifier() {
        when(currentUserResolver.requireAuthenticatedUser()).thenReturn(sampleCustomer());

        CreateDepositRequestDto req = new CreateDepositRequestDto();
        req.setSoCCCD("052205011255");

        ResponseEntity<ApiResponse<Map<String, Object>>> res = depositController.createDeposit(req);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertNotNull(res.getBody());
        assertFalse(res.getBody().isSuccess());
    }

    @Test
    @DisplayName("CurrentUserResolver chặn request chưa xác thực và chặn truy cập tài nguyên người khác")
    void currentUserResolverEnforcesAuthAndOwnership() {
        CurrentUserResolver resolver = new CurrentUserResolver(nguoiDungRepository);

        SecurityContextHolder.clearContext();
        AppException unauthEx = assertThrows(AppException.class, resolver::requireAuthenticatedUser);
        assertEquals(HttpStatus.UNAUTHORIZED, unauthEx.getStatus());

        NguoiDung owner = sampleCustomer();
        NguoiDung otherCustomer = NguoiDung.builder()
                .hoTen("Khách Khác")
                .email("other@autohub.vn")
                .vaiTro(VaiTroNguoiDung.ROLE_CUSTOMER)
                .build();
        otherCustomer.setId(99L);

        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("other@autohub.vn", null, Collections.emptyList())
        );
        when(nguoiDungRepository.findByEmail("other@autohub.vn")).thenReturn(Optional.of(otherCustomer));

        NguoiDung resolved = resolver.requireAuthenticatedUser();
        assertEquals(99L, resolved.getId());

        AppException forbiddenEx = assertThrows(AppException.class,
                () -> resolver.assertOwnerOrStaff(owner, resolved, "phiếu cọc"));
        assertEquals(HttpStatus.FORBIDDEN, forbiddenEx.getStatus());
    }
}
