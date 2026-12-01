package com.autohub.core.ai.tools;

import com.autohub.common.security.CurrentUserResolver;
import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.car.repository.PhienBanXeRepository;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.engagement.service.TestDriveBookingService;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class BookTestDriveTool {

    private final LichHenLaiThuRepository lichHenLaiThuRepository;
    private final PhienBanXeRepository phienBanXeRepository;
    private final ShowroomRepository showroomRepository;
    private final NguoiDungRepository nguoiDungRepository;
    private final CurrentUserResolver currentUserResolver;
    private final TestDriveBookingService testDriveBookingService;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class BookingResult {
        private boolean success;
        private Long bookingId;
        private String message;
        private String tenKhachHang;
        private String soDienThoai;
        private String tenXe;
        private String tenShowroom;
        private String diaChiShowroom;
        private String thoiGianHen;
        private String trangThai;
    }

    @Tool(description = "Tạo lịch hẹn đăng ký lái thử xe cho khách hàng vào hệ thống AutoHub. " +
            "Ghi nhận thông tin người đăng ký, mẫu xe muốn lái thử, showroom trải nghiệm và thời gian hẹn vào CSDL dbo.lich_hen_lai_thu.")
    @Transactional
    public BookingResult bookTestDrive(
            @ToolParam(description = "Họ và tên khách hàng đăng ký lái thử") String hoTenKhach,
            @ToolParam(description = "Số điện thoại liên hệ của khách hàng (10 chữ số)") String soDienThoai,
            @ToolParam(description = "Tên mẫu xe hoặc từ khóa phiên bản muốn lái thử (ví dụ: VF8, SantaFe, Track Edition)") String vehicleKeyword,
            @ToolParam(description = "Tên thành phố hoặc showroom muốn lái thử (ví dụ: Hà Nội, Cầu Giấy, TP.HCM, Đà Nẵng)") String showroomKeyword,
            @ToolParam(description = "Thời gian hẹn dự kiến (ví dụ: '2026-11-25T09:00' hoặc '09:00 ngày 25/11/2026')") String appointmentTime,
            @ToolParam(description = "Ghi chú thêm của khách (tùy chọn)") String note) {
        log.info("[Spring AI Tool] bookTestDrive: khách={}, SĐT={}, xe={}, showroom={}, time={}",
                hoTenKhach, soDienThoai, vehicleKeyword, showroomKeyword, appointmentTime);

        try {
            // 1. Match active car variant without silent wrong-model fallback
            List<PhienBanXe> activeCars = phienBanXeRepository.findAll().stream()
                    .filter(c -> !c.isDeleted() && c.isDangHoatDong())
                    .toList();
            String vKw = vehicleKeyword != null ? vehicleKeyword.trim().toLowerCase() : "";
            PhienBanXe matchedCar = vKw.isBlank()
                    ? (activeCars.isEmpty() ? null : activeCars.get(0))
                    : activeCars.stream()
                            .filter(c -> c.getTenPhienBan().toLowerCase().contains(vKw)
                                    || (c.getDongXe() != null && c.getDongXe().getTenDongXe().toLowerCase().contains(vKw)))
                            .findFirst()
                            .orElse(null);

            if (matchedCar == null) {
                return BookingResult.builder()
                        .success(false)
                        .message("Không tìm thấy dòng xe phù hợp với yêu cầu: " + vehicleKeyword)
                        .build();
            }

            // 2. Match active showroom without silent wrong-branch fallback
            List<Showroom> activeShowrooms = showroomRepository.findAll().stream()
                    .filter(Showroom::isDangHoatDong)
                    .toList();
            String sKw = showroomKeyword != null ? showroomKeyword.trim().toLowerCase() : "";
            Showroom matchedShowroom = sKw.isBlank()
                    ? (activeShowrooms.isEmpty() ? null : activeShowrooms.get(0))
                    : activeShowrooms.stream()
                            .filter(s -> s.getTenShowroom().toLowerCase().contains(sKw)
                                    || (s.getDiaChi() != null && s.getDiaChi().toLowerCase().contains(sKw)))
                            .findFirst()
                            .orElse(null);

            if (matchedShowroom == null) {
                return BookingResult.builder()
                        .success(false)
                        .message("Không tìm thấy showroom đang hoạt động phù hợp với yêu cầu: " + showroomKeyword)
                        .build();
            }

            // 3. Parse requested appointment datetime
            LocalDateTime bookingDateTime = parseBookingDateTime(appointmentTime);

            // 4. Identify authenticated customer first, or match by phone number (never fall back to an arbitrary account)
            NguoiDung customer = currentUserResolver != null ? currentUserResolver.findAuthenticatedUserOrNull() : null;
            String normalizedPhoneInput = soDienThoai != null ? soDienThoai.replaceAll("\\s+", "") : "";
            if (customer == null && !normalizedPhoneInput.isBlank()) {
                customer = nguoiDungRepository.findBySoDienThoai(normalizedPhoneInput).orElse(null);
            }
            if (customer == null) {
                return BookingResult.builder()
                        .success(false)
                        .message("Quý khách vui lòng đăng nhập tài khoản thành viên AutoHub (hoặc cung cấp số điện thoại đã đăng ký) để đặt lịch hẹn lái thử.")
                        .build();
            }

            String phoneToValidate = !normalizedPhoneInput.isBlank() ? normalizedPhoneInput : customer.getSoDienThoai();
            String diaDiem = matchedShowroom.getTenShowroom();

            // 5. Enforce unified business rules (24h, showroom hours, UX_lh_pending, user overlap, phone overlap, showroom/demo capacity)
            TestDriveBookingService.BookingValidationResult validation = testDriveBookingService.validateNewBooking(
                    customer, matchedCar, matchedShowroom, bookingDateTime, true, phoneToValidate, diaDiem
            );
            if (!validation.isValid()) {
                return BookingResult.builder()
                        .success(false)
                        .message(validation.getErrorMessage())
                        .build();
            }

            LichHenLaiThu booking = LichHenLaiThu.builder()
                    .nguoiDung(customer)
                    .phienBanXe(matchedCar)
                    .showroom(matchedShowroom)
                    .thoiGianHen(bookingDateTime)
                    .thoiLuongPhut(TestDriveBookingService.DEFAULT_DURATION_MINUTES)
                    .diaDiemLaiThu(diaDiem)
                    .hoTenKhach(hoTenKhach != null && !hoTenKhach.isBlank() ? hoTenKhach.trim() : customer.getHoTen())
                    .soDienThoaiKhach(validation.getNormalizedPhone())
                    .camKetGPLX(true)
                    .trangThai(TrangThaiLichHen.PENDING)
                    .ghiChu(note != null && !note.isBlank() ? note : "Đăng ký tự động qua Trợ lý AI AutoHub")
                    .ngayTao(LocalDateTime.now())
                    .build();

            LichHenLaiThu saved = lichHenLaiThuRepository.save(booking);
            log.info("[Spring AI Tool] Đăng ký lịch lái thử thành công! ID={}", saved.getId());

            DateTimeFormatter dtf = DateTimeFormatter.ofPattern("HH:mm 'ngày' dd/MM/yyyy");
            return BookingResult.builder()
                    .success(true)
                    .bookingId(saved.getId())
                    .message(
                            "Đăng ký lịch lái thử xe thành công! Chuyên viên showroom sẽ liên hệ quý khách trước 30 phút để xác nhận.")
                    .tenKhachHang(booking.getHoTenKhach())
                    .soDienThoai(booking.getSoDienThoaiKhach())
                    .tenXe(matchedCar.getTenPhienBan())
                    .tenShowroom(matchedShowroom.getTenShowroom())
                    .diaChiShowroom(matchedShowroom.getDiaChi())
                    .thoiGianHen(bookingDateTime.format(dtf))
                    .trangThai("PENDING (Chờ nhân viên showroom xếp xe demo)")
                    .build();

        } catch (Exception ex) {
            log.error("[Spring AI Tool] Lỗi khi đăng ký lái thử: {}", ex.getMessage(), ex);
            return BookingResult.builder()
                    .success(false)
                    .message("Không thể khởi tạo lịch hẹn: " + ex.getMessage())
                    .build();
        }
    }

    public static LocalDateTime parseBookingDateTime(String text) {
        LocalDate targetDate = LocalDate.now().plusDays(1); // Mặc định là ngày mai!
        int hour = 10;
        int minute = 0;

        if (text != null && !text.isBlank()) {
            String lower = text.toLowerCase();

            // Nếu chuỗi chứa định dạng ISO: 2026-11-21T10:00
            if (text.contains("T") && text.length() >= 16) {
                try {
                    return LocalDateTime.parse(text.substring(0, 16));
                } catch (Exception ignored) {
                }
            }

            // 1. Phân giải ngày
            if (lower.contains("hôm nay") || lower.contains("chiều nay") || lower.contains("sáng nay")) {
                targetDate = LocalDate.now();
            } else if (lower.contains("ngày kia") || lower.contains("ngày mốt") || lower.contains("hôm sau")) {
                targetDate = LocalDate.now().plusDays(2);
            } else if (lower.contains("ngày mai") || lower.contains("mai")) {
                targetDate = LocalDate.now().plusDays(1);
            } else if (lower.contains("thứ 7") || lower.contains("thứ bảy") || lower.contains("t7")) {
                targetDate = LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SATURDAY));
            } else if (lower.contains("chủ nhật") || lower.contains("cn")) {
                targetDate = LocalDate.now().with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.SUNDAY));
            }

            // 2. Phân giải giờ (10 giờ, 10h, 10:00, 14h, 9h sáng, 23h...)
            Matcher mHourMin = Pattern.compile("(\\d{1,2})[h:](\\d{2})").matcher(lower);
            if (mHourMin.find()) {
                int parsedHour = Integer.parseInt(mHourMin.group(1));
                int parsedMin = Integer.parseInt(mHourMin.group(2));
                if (parsedHour >= 0 && parsedHour <= 23 && parsedMin >= 0 && parsedMin <= 59) {
                    hour = parsedHour;
                    minute = parsedMin;
                }
            } else {
                Matcher mHour = Pattern.compile("(\\d{1,2})\\s*(giờ|h|am|pm)").matcher(lower);
                if (mHour.find()) {
                    int val = Integer.parseInt(mHour.group(1));
                    if (val >= 0 && val <= 23) {
                        hour = val;
                    }
                }
                if ((lower.contains("chiều") || lower.contains("tối") || lower.contains("pm")) && hour < 12) {
                    hour += 12;
                }
            }
        }

        return targetDate.atTime(hour, minute);
    }
}