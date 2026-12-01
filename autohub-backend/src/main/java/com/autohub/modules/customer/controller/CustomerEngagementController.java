package com.autohub.modules.customer.controller;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.security.CurrentUserResolver;
import com.autohub.core.car.entity.HinhAnhXe;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.repository.HinhAnhXeRepository;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.entity.YeuCauTuVan;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.engagement.service.TestDriveBookingService;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.enums.TrangThaiYeuCauTuVan;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.entity.NguoiDung;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/customer/engagement")
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomerEngagementController {

    private final LichHenLaiThuRepository lichHenLaiThuRepository;
    private final YeuCauTuVanRepository yeuCauTuVanRepository;
    private final CurrentUserResolver currentUserResolver;
    private final PhienBanXeRepository phienBanXeRepository;
    private final ShowroomRepository showroomRepository;
    private final HinhAnhXeRepository hinhAnhXeRepository;
    private final XeDemoRepository xeDemoRepository;
    private final TestDriveBookingService testDriveBookingService;

    @Getter
    @Setter
    public static class BookTestDriveDto {
        private Long customerId;
        private Long phienBanId;
        private Long showroomId;
        private String hoTenKhach;
        private String soDienThoaiKhach;
        private String diaDiemLaiThu;
        private String thoiGianHen;
        private Boolean camKetGplx;
        private String ghiChu;
    }

    @GetMapping("/showrooms")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getActiveShowrooms() {
        DateTimeFormatter hourFmt = DateTimeFormatter.ofPattern("HH:mm");
        List<Map<String, Object>> showrooms = showroomRepository.findAllByOrderByIdAsc().stream()
                .filter(Showroom::isDangHoatDong)
                .map(sr -> {
                    List<XeDemo> demos = xeDemoRepository.findByShowroomIdOrderByIdDesc(sr.getId());
                    long readyDemoCount = demos.stream()
                            .filter(d -> d.isDangHoatDong() && d.getTrangThai() != TrangThaiXeDemo.BAO_DUONG)
                            .count();
                    Map<String, Object> item = new HashMap<>();
                    item.put("id", sr.getId());
                    item.put("tenShowroom", sr.getTenShowroom());
                    item.put("diaChi", sr.getDiaChi());
                    item.put("soDienThoai", sr.getSoDienThoai());
                    item.put("gioMoCua", sr.getGioMoCua() != null ? sr.getGioMoCua().format(hourFmt) : "08:00");
                    item.put("gioDongCua", sr.getGioDongCua() != null ? sr.getGioDongCua().format(hourFmt) : "18:00");
                    item.put("provinceName", sr.getTinhThanh() != null ? sr.getTinhThanh().getTenTinh() : "");
                    item.put("demoCarCount", readyDemoCount);
                    return item;
                })
                .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.ok(showrooms, "Lấy danh sách showroom đang hoạt động thành công"));
    }

    @GetMapping("/test-drives")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getMyTestDrives(@RequestParam(required = false) Long customerId) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        List<LichHenLaiThu> list = lichHenLaiThuRepository.findByNguoiDungId(user.getId());

        List<Map<String, Object>> dtos = list.stream().map(this::mapTestDriveToDto).collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.ok(dtos, "Lấy danh sách lịch hẹn lái thử thành công"));
    }

    @GetMapping("/test-drives/booked-slots")
    public ResponseEntity<ApiResponse<List<String>>> getBookedSlots(
            @RequestParam String date,
            @RequestParam(required = false) Long showroomId,
            @RequestParam(required = false) Long variantId
    ) {
        LocalDate targetDate;
        try {
            targetDate = LocalDate.parse(date);
        } catch (Exception e) {
            return ResponseEntity.ok(ApiResponse.ok(Collections.emptyList(), "Ngày không đúng định dạng YYYY-MM-DD"));
        }

        NguoiDung currentUser = currentUserResolver.findAuthenticatedUserOrNull();
        List<String> bookedSlots = testDriveBookingService.getBookedSlotsForDate(targetDate, showroomId, variantId, currentUser);
        return ResponseEntity.ok(ApiResponse.ok(bookedSlots, "Lấy danh sách khung giờ đã kín lịch thành công"));
    }

    @PostMapping("/test-drives")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> bookTestDrive(@RequestBody BookTestDriveDto req) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();

        if (req.getPhienBanId() == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Vui lòng chọn phiên bản xe muốn lái thử."));
        }
        PhienBanXe pb = phienBanXeRepository.findById(req.getPhienBanId()).orElse(null);

        if (req.getShowroomId() == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error("Vui lòng chọn showroom phục vụ lái thử."));
        }
        Showroom sr = showroomRepository.findById(req.getShowroomId()).orElse(null);

        // Parse appointment datetime
        LocalDateTime bookingTime = null;
        if (req.getThoiGianHen() == null || req.getThoiGianHen().isBlank()) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Vui lòng chọn ngày và khung giờ hẹn lái thử."
            ));
        }

        String rawTime = req.getThoiGianHen().trim();
        for (DateTimeFormatter fmt : List.of(
                DateTimeFormatter.ISO_LOCAL_DATE_TIME,
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"),
                DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        )) {
            try {
                bookingTime = LocalDateTime.parse(rawTime, fmt);
                break;
            } catch (Exception ignored) {
            }
        }
        if (bookingTime == null) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Định dạng thời gian hẹn không hợp lệ. Vui lòng gửi theo chuẩn yyyy-MM-ddTHH:mm:ss."
            ));
        }

        String rawPhone = (req.getSoDienThoaiKhach() != null && !req.getSoDienThoaiKhach().isBlank())
                ? req.getSoDienThoaiKhach()
                : (user != null ? user.getSoDienThoai() : null);
        String diaDiem = (req.getDiaDiemLaiThu() != null && !req.getDiaDiemLaiThu().isBlank())
                ? req.getDiaDiemLaiThu().trim()
                : (sr != null ? sr.getTenShowroom() : null);

        TestDriveBookingService.BookingValidationResult validation = testDriveBookingService.validateNewBooking(
                user, pb, sr, bookingTime, req.getCamKetGplx(), rawPhone, diaDiem
        );
        if (!validation.isValid()) {
            return ResponseEntity.badRequest().body(ApiResponse.error(validation.getErrorMessage()));
        }

        String hoTen = (req.getHoTenKhach() != null && !req.getHoTenKhach().isBlank())
                ? req.getHoTenKhach().trim()
                : (user != null && user.getHoTen() != null ? user.getHoTen() : "Khách hàng");

        LichHenLaiThu item = LichHenLaiThu.builder()
                .nguoiDung(user)
                .phienBanXe(pb)
                .showroom(sr)
                .hoTenKhach(hoTen)
                .soDienThoaiKhach(validation.getNormalizedPhone())
                .diaDiemLaiThu(diaDiem != null ? diaDiem : sr.getTenShowroom())
                .thoiGianHen(bookingTime)
                .thoiLuongPhut(TestDriveBookingService.DEFAULT_DURATION_MINUTES)
                .camKetGPLX(req.getCamKetGplx() != null ? req.getCamKetGplx() : true)
                .ghiChu(req.getGhiChu())
                .trangThai(TrangThaiLichHen.PENDING)
                .ngayTao(LocalDateTime.now())
                .build();

        LichHenLaiThu saved = lichHenLaiThuRepository.save(item);
        return ResponseEntity.ok(ApiResponse.ok(mapTestDriveToDto(saved), "Đặt lịch hẹn lái thử thành công"));
    }

    @PostMapping("/test-drives/{id}/cancel")
    @Transactional
    public ResponseEntity<ApiResponse<Map<String, Object>>> cancelTestDrive(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        LichHenLaiThu item = lichHenLaiThuRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy lịch hẹn ID: " + id));
        currentUserResolver.assertOwnerOrStaff(item.getNguoiDung(), user, "lịch hẹn lái thử");

        if (item.getTrangThai() == TrangThaiLichHen.COMPLETED) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Lịch hẹn này đã hoàn thành trải nghiệm thực tế tại Showroom, không thể hủy."
            ));
        }

        if (item.getTrangThai() == TrangThaiLichHen.EXPIRED) {
            return ResponseEntity.badRequest().body(ApiResponse.error(
                    "Lịch hẹn này đã hết hạn duyệt, không thể hủy."
            ));
        }

        if (item.getTrangThai() == TrangThaiLichHen.CANCELLED) {
            return ResponseEntity.ok(ApiResponse.ok(mapTestDriveToDto(item), "Lịch hẹn này đã được hủy trước đó."));
        }

        String reason = "Khách hàng yêu cầu hủy lịch";
        if (body != null && body.get("reason") != null && !body.get("reason").toString().isBlank()) {
            reason = body.get("reason").toString();
        }

        item.setTrangThai(TrangThaiLichHen.CANCELLED);
        if (item.getGhiChu() != null) {
            item.setGhiChu(item.getGhiChu() + " | [Lý do hủy: " + reason + "]");
        } else {
            item.setGhiChu("[Lý do hủy: " + reason + "]");
        }

        // Release demo car if assigned
        if (item.getXeDemo() != null) {
            XeDemo demo = item.getXeDemo();
            if (demo.getTrangThai() == TrangThaiXeDemo.DANG_CHAY_THU) {
                demo.setTrangThai(TrangThaiXeDemo.SAN_SANG);
                xeDemoRepository.save(demo);
            }
        }

        LichHenLaiThu saved = lichHenLaiThuRepository.saveAndFlush(item);
        return ResponseEntity.ok(ApiResponse.ok(mapTestDriveToDto(saved), "Đã hủy lịch hẹn lái thử thành công. Xe Demo đã được giải phóng khung giờ."));
    }

    @GetMapping("/consultations")
    public ResponseEntity<ApiResponse<List<YeuCauTuVan>>> getMyConsultations() {
        NguoiDung user = currentUserResolver.requireAuthenticatedUser();
        List<YeuCauTuVan> list = currentUserResolver.isStaffOrAdmin(user)
                ? yeuCauTuVanRepository.findAll()
                : yeuCauTuVanRepository.findAll().stream()
                        .filter(c -> c.getEmail() != null && c.getEmail().equalsIgnoreCase(user.getEmail()))
                        .collect(Collectors.toList());
        return ResponseEntity.ok(ApiResponse.ok(list, "Lấy danh sách yêu cầu tư vấn thành công"));
    }

    @PostMapping("/consultations")
    @Transactional
    public ResponseEntity<ApiResponse<YeuCauTuVan>> submitConsultation(@RequestBody YeuCauTuVan request) {
        if (request.getNgayGui() == null) {
            request.setNgayGui(LocalDateTime.now());
        }
        if (request.getTrangThai() == null) {
            request.setTrangThai(TrangThaiYeuCauTuVan.PENDING);
        }
        YeuCauTuVan saved = yeuCauTuVanRepository.save(request);
        return ResponseEntity.ok(ApiResponse.ok(saved, "Gửi yêu cầu tư vấn thành công. Đội ngũ chuyên viên sẽ liên hệ trong khung giờ bạn chọn!"));
    }

    private Map<String, Object> mapTestDriveToDto(LichHenLaiThu l) {
        Map<String, Object> map = new HashMap<>();
        map.put("id", l.getId());
        map.put("bookingCode", "#TD-" + (l.getId() < 100 ? "0" + l.getId() : l.getId()));

        String modelName = "AutoHub GT-e";
        String variantName = "GT-e Performance Dual-Motor AWD";
        String carImageUrl = "https://images.unsplash.com/photo-1617788138017-80ad40651399?w=1200";

        if (l.getPhienBanXe() != null) {
            variantName = l.getPhienBanXe().getTenPhienBan();
            if (l.getPhienBanXe().getDongXe() != null) {
                modelName = l.getPhienBanXe().getDongXe().getTenDongXe();
            }
            try {
                List<HinhAnhXe> imgs = hinhAnhXeRepository.findByPhienBanXeIdOrderByThuTuHienThiAsc(l.getPhienBanXe().getId());
                if (imgs != null && !imgs.isEmpty() && imgs.get(0).getDuongDan() != null) {
                    carImageUrl = imgs.get(0).getDuongDan();
                }
            } catch (Exception ignored) {}
        }
        map.put("carModelName", modelName);
        map.put("carVariant", variantName);
        map.put("carImageUrl", carImageUrl);

        String showroomName = "Showroom AutoHub";
        String showroomAddress = l.getDiaDiemLaiThu() != null ? l.getDiaDiemLaiThu() : "";
        if (l.getShowroom() != null) {
            showroomName = l.getShowroom().getTenShowroom();
            if (showroomAddress.isBlank() && l.getShowroom().getDiaChi() != null) {
                showroomAddress = l.getShowroom().getDiaChi();
            }
        }
        boolean isHome = l.getDiaDiemLaiThu() != null && l.getDiaDiemLaiThu().toLowerCase().contains("tại nhà");
        map.put("showroomName", showroomName);
        map.put("showroomAddress", showroomAddress);
        map.put("locationType", isHome ? "HOME" : "SHOWROOM");

        if (l.getThoiGianHen() != null) {
            map.put("bookingDate", l.getThoiGianHen().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
            int duration = TestDriveBookingService.resolveDuration(l);
            map.put("timeSlot", l.getThoiGianHen().format(DateTimeFormatter.ofPattern("HH:mm")) + " - " + l.getThoiGianHen().plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm")));
        } else {
            map.put("bookingDate", "Hôm nay");
            map.put("timeSlot", "08:30 - 09:30");
        }

        map.put("status", l.getTrangThai() != null ? l.getTrangThai().name() : "PENDING");
        map.put("hasDrivingLicense", l.isCamKetGPLX());
        map.put("demoCarPlate", l.getXeDemo() != null ? l.getXeDemo().getBienSo() + " (Xe Demo)" : null);
        map.put("consultantName", l.getXeDemo() != null ? "Chuyên viên kỹ thuật Showroom" : null);
        map.put("evaluationNote", l.getBienBanDanhGia() != null ? l.getBienBanDanhGia() : l.getGhiChu());
        map.put("createdAt", l.getNgayTao() != null ? l.getNgayTao().toString() : LocalDateTime.now().toString());
        return map;
    }
}


