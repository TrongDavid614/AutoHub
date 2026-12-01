package com.autohub.core.engagement.service;

import com.autohub.core.car.entity.PhienBanXe;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.ShowroomRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.entity.NguoiDung;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Shared domain service enforcing unified test-drive scheduling rules across Customer Web, AI Copilot, and Staff Dispatch.
 */
@Service
@RequiredArgsConstructor
public class TestDriveBookingService {

    public static final int DEFAULT_DURATION_MINUTES = 60;
    public static final int DEFAULT_SHOWROOM_CONCURRENT_SLOTS = 3;

    public static final List<String> STANDARD_TIME_SLOTS = List.of(
            "08:30 - 09:30",
            "10:00 - 11:00",
            "11:30 - 12:30",
            "13:30 - 14:30",
            "15:00 - 16:00",
            "16:30 - 17:30"
    );

    public static final Set<TrangThaiLichHen> ACTIVE_SLOT_STATUSES = EnumSet.of(
            TrangThaiLichHen.PENDING,
            TrangThaiLichHen.CONFIRMED
    );

    private static final DateTimeFormatter HOUR_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final LichHenLaiThuRepository lichHenLaiThuRepository;
    private final ShowroomRepository showroomRepository;
    private final XeDemoRepository xeDemoRepository;

    @Getter
    @Builder
    public static class BookingValidationResult {
        private final boolean valid;
        private final String errorMessage;
        private final String normalizedPhone;

        public static BookingValidationResult ok(String normalizedPhone) {
            return BookingValidationResult.builder()
                    .valid(true)
                    .normalizedPhone(normalizedPhone)
                    .build();
        }

        public static BookingValidationResult error(String message) {
            return BookingValidationResult.builder()
                    .valid(false)
                    .errorMessage(message)
                    .build();
        }
    }

    /**
     * Checks half-open time interval overlap: [startA, endA) intersects [startB, endB).
     */
    public static boolean isOverlapping(LocalDateTime startA, int durationA, LocalDateTime startB, int durationB) {
        if (startA == null || startB == null) {
            return false;
        }
        LocalDateTime endA = startA.plusMinutes(durationA > 0 ? durationA : DEFAULT_DURATION_MINUTES);
        LocalDateTime endB = startB.plusMinutes(durationB > 0 ? durationB : DEFAULT_DURATION_MINUTES);
        return startA.isBefore(endB) && startB.isBefore(endA);
    }

    public static int resolveDuration(LichHenLaiThu lh) {
        return (lh != null && lh.getThoiLuongPhut() != null && lh.getThoiLuongPhut() > 0)
                ? lh.getThoiLuongPhut()
                : DEFAULT_DURATION_MINUTES;
    }

    /**
     * Validates all business rules before creating a test drive booking.
     */
    public BookingValidationResult validateNewBooking(
            NguoiDung user,
            PhienBanXe variant,
            Showroom showroom,
            LocalDateTime bookingTime,
            Boolean camKetGplx,
            String rawPhone,
            String diaDiemLaiThu
    ) {
        // 1. Driving license pledge (CK_lh_gplx)
        if (Boolean.FALSE.equals(camKetGplx)) {
            return BookingValidationResult.error(
                    "Theo quy định an toàn và pháp luật giao thông, quý khách bắt buộc phải có Giấy phép lái xe (GPLX) hợp lệ để tham gia trải nghiệm lái thử!"
            );
        }

        // 2. Validate phone number strictly (CK_lh_sdt)
        String normalizedPhone = rawPhone != null ? rawPhone.replaceAll("\\s+", "") : "";
        if (!normalizedPhone.matches("^0[0-9]{9}$")) {
            return BookingValidationResult.error(
                    "Số điện thoại liên hệ không hợp lệ (bắt buộc gồm 10 chữ số và bắt đầu bằng số 0)."
            );
        }

        // 3. Validate car variant and showroom active status
        if (variant == null || variant.isDeleted() || !variant.isDangHoatDong()) {
            return BookingValidationResult.error(
                    "Phiên bản xe đã chọn không tồn tại hoặc hiện đã ngừng hỗ trợ lái thử."
            );
        }
        if (showroom == null || !showroom.isDangHoatDong()) {
            return BookingValidationResult.error(
                    "Showroom đã chọn không tồn tại hoặc hiện đang tạm ngưng hoạt động."
            );
        }

        // 4. Validate home test-drive address when location indicates HOME
        if (diaDiemLaiThu != null && diaDiemLaiThu.toLowerCase().contains("tại nhà")) {
            String trimmed = diaDiemLaiThu.trim();
            if ("tại địa chỉ nhà riêng khách hàng".equalsIgnoreCase(trimmed)
                    || "lái thử tại nhà".equalsIgnoreCase(trimmed)
                    || trimmed.length() < 15) {
                return BookingValidationResult.error(
                        "Quý khách vui lòng nhập rõ địa chỉ cụ thể khi chọn hình thức lái thử tại nhà / nơi làm việc."
                );
            }
        }

        // 5. Enforce 24-hour advance booking rule (CK_lh_24h)
        if (bookingTime == null) {
            return BookingValidationResult.error("Vui lòng chọn ngày và khung giờ hẹn lái thử.");
        }
        if (bookingTime.isBefore(LocalDateTime.now().plusHours(24))) {
            return BookingValidationResult.error(
                    "Quy định hệ thống: Lịch hẹn lái thử bắt buộc phải đặt trước tối thiểu 24 giờ để Showroom chuẩn bị kỹ thuật và sạc pin 100% cho xe Demo!"
            );
        }

        // 6. Validate showroom operating hours
        LocalTime openTime = showroom.getGioMoCua() != null ? showroom.getGioMoCua() : LocalTime.of(8, 0);
        LocalTime closeTime = showroom.getGioDongCua() != null ? showroom.getGioDongCua() : LocalTime.of(18, 0);
        LocalTime startLocalTime = bookingTime.toLocalTime();
        LocalTime endLocalTime = startLocalTime.plusMinutes(DEFAULT_DURATION_MINUTES);
        if (startLocalTime.isBefore(openTime)
                || startLocalTime.isAfter(closeTime)
                || endLocalTime.isBefore(startLocalTime)
                || endLocalTime.isAfter(closeTime)) {
            return BookingValidationResult.error(
                    "Thời điểm hẹn lái thử phải nằm trong giờ hoạt động của showroom ("
                            + openTime.format(HOUR_FMT) + " - " + closeTime.format(HOUR_FMT)
                            + "). Quý khách vui lòng chọn khung giờ khác!"
            );
        }

        // 7. Enforce at most 1 PENDING booking per customer (UX_lh_pending)
        List<LichHenLaiThu> userBookings = user != null
                ? lichHenLaiThuRepository.findByNguoiDungId(user.getId())
                : Collections.emptyList();
        LichHenLaiThu existingPending = userBookings.stream()
                .filter(lh -> lh.getTrangThai() == TrangThaiLichHen.PENDING)
                .findFirst()
                .orElse(null);
        if (existingPending != null) {
            return BookingValidationResult.error(
                    "Quý khách đang có lịch hẹn lái thử đang chờ duyệt (Mã #" + existingPending.getId()
                            + "). Vui lòng hoàn thành hoặc hủy lịch hẹn cũ trước khi đăng ký mới theo quy chế hệ thống!"
            );
        }

        // 8. Check customer overlapping schedule (both PENDING and CONFIRMED, across all showrooms & cars)
        List<LichHenLaiThu> userActiveOverlap = userBookings.stream()
                .filter(lh -> lh.getTrangThai() != null && ACTIVE_SLOT_STATUSES.contains(lh.getTrangThai()))
                .filter(lh -> isOverlapping(lh.getThoiGianHen(), resolveDuration(lh), bookingTime, DEFAULT_DURATION_MINUTES))
                .toList();
        if (!userActiveOverlap.isEmpty()) {
            return BookingValidationResult.error(
                    "Quý khách đã có lịch hẹn lái thử khác trùng hoặc giao thời gian với khung giờ "
                            + bookingTime.format(DATE_TIME_FMT)
                            + ". Không thể đặt trùng lịch!"
            );
        }

        // Query active bookings in a window around bookingTime once for phone + showroom capacity checks
        LocalDateTime windowStart = bookingTime.toLocalDate().atStartOfDay().minusHours(2);
        LocalDateTime windowEnd = bookingTime.toLocalDate().atTime(23, 59, 59).plusHours(2);
        List<LichHenLaiThu> dayActiveBookings = lichHenLaiThuRepository
                .findByThoiGianHenBetweenAndTrangThaiIn(windowStart, windowEnd, ACTIVE_SLOT_STATUSES);

        // Also guard duplicate booking by phone number at the same overlapping time
        boolean phoneOverlap = dayActiveBookings.stream()
                .filter(lh -> lh.getSoDienThoaiKhach() != null
                        && normalizedPhone.equals(lh.getSoDienThoaiKhach().replaceAll("\\s+", "")))
                .anyMatch(lh -> isOverlapping(lh.getThoiGianHen(), resolveDuration(lh), bookingTime, DEFAULT_DURATION_MINUTES));
        if (phoneOverlap) {
            return BookingValidationResult.error(
                    "Số điện thoại " + normalizedPhone + " đã được đăng ký cho một lịch lái thử khác trong khung giờ "
                            + bookingTime.format(DATE_TIME_FMT) + "."
            );
        }

        // 9. Showroom-scoped capacity & demo car availability check
        List<XeDemo> showroomDemos = xeDemoRepository.findByShowroomIdOrderByIdDesc(showroom.getId());
        int variantCapacity = resolveVariantCapacityAtShowroom(showroomDemos, variant.getId());
        if (variantCapacity == 0) {
            return BookingValidationResult.error(
                    "Hiện tất cả xe Demo của phiên bản " + variant.getTenPhienBan()
                            + " tại " + showroom.getTenShowroom()
                            + " đang bảo dưỡng hoặc tạm ngưng phục vụ. Quý khách vui lòng chọn showroom hoặc mẫu xe khác!"
            );
        }

        int showroomCapacity = resolveShowroomConcurrentCapacity(showroomDemos);
        if (showroomCapacity == 0) {
            return BookingValidationResult.error(
                    showroom.getTenShowroom() + " hiện không có xe Demo nào sẵn sàng phục vụ lái thử. Quý khách vui lòng chọn chi nhánh khác!"
            );
        }

        List<LichHenLaiThu> overlappingShowroomBookings = dayActiveBookings.stream()
                .filter(lh -> lh.getShowroom() != null && showroom.getId().equals(lh.getShowroom().getId()))
                .filter(lh -> isOverlapping(lh.getThoiGianHen(), resolveDuration(lh), bookingTime, DEFAULT_DURATION_MINUTES))
                .toList();

        long overlappingVariantCount = overlappingShowroomBookings.stream()
                .filter(lh -> lh.getPhienBanXe() != null && variant.getId().equals(lh.getPhienBanXe().getId()))
                .count();
        if (overlappingVariantCount >= variantCapacity) {
            return BookingValidationResult.error(
                    "Xe Demo phiên bản " + variant.getTenPhienBan() + " tại " + showroom.getTenShowroom()
                            + " đã kín suất (" + overlappingVariantCount + "/" + variantCapacity
                            + " xe) trong khung giờ " + bookingTime.format(DATE_TIME_FMT)
                            + ". Vui lòng chọn khung giờ hoặc showroom khác!"
            );
        }

        if (overlappingShowroomBookings.size() >= showroomCapacity) {
            return BookingValidationResult.error(
                    showroom.getTenShowroom() + " đã đạt giới hạn tiếp nhận tối đa ("
                            + showroomCapacity + " ca lái thử đồng thời) trong khung giờ "
                            + bookingTime.format(DATE_TIME_FMT)
                            + ". Quý khách vui lòng chọn khung giờ hoặc chi nhánh khác!"
            );
        }

        return BookingValidationResult.ok(normalizedPhone);
    }

    /**
     * Returns booked standard slot strings ("HH:mm - HH:mm") for the given date, showroom, variant, and optional authenticated user.
     */
    public List<String> getBookedSlotsForDate(LocalDate targetDate, Long showroomId, Long variantId, NguoiDung currentUser) {
        LocalDateTime windowStart = targetDate.atStartOfDay().minusHours(2);
        LocalDateTime windowEnd = targetDate.atTime(23, 59, 59).plusHours(2);
        List<LichHenLaiThu> dayActiveBookings = lichHenLaiThuRepository
                .findByThoiGianHenBetweenAndTrangThaiIn(windowStart, windowEnd, ACTIVE_SLOT_STATUSES);

        List<XeDemo> showroomDemos = showroomId != null
                ? xeDemoRepository.findByShowroomIdOrderByIdDesc(showroomId)
                : Collections.emptyList();

        Integer variantCapacity = (showroomId != null && variantId != null)
                ? resolveVariantCapacityAtShowroom(showroomDemos, variantId)
                : null;
        int showroomCapacity = showroomId != null
                ? resolveShowroomConcurrentCapacity(showroomDemos)
                : DEFAULT_SHOWROOM_CONCURRENT_SLOTS;

        List<LichHenLaiThu> userBookings = currentUser != null
                ? lichHenLaiThuRepository.findByNguoiDungId(currentUser.getId()).stream()
                        .filter(lh -> lh.getTrangThai() != null && ACTIVE_SLOT_STATUSES.contains(lh.getTrangThai()))
                        .toList()
                : Collections.emptyList();

        List<String> bookedSlots = new ArrayList<>();
        for (String slotRange : STANDARD_TIME_SLOTS) {
            LocalTime slotStartLocal = parseSlotStart(slotRange);
            if (slotStartLocal == null) continue;
            LocalDateTime slotStart = targetDate.atTime(slotStartLocal);

            boolean userConflict = userBookings.stream()
                    .anyMatch(lh -> isOverlapping(lh.getThoiGianHen(), resolveDuration(lh), slotStart, DEFAULT_DURATION_MINUTES));
            if (userConflict) {
                bookedSlots.add(slotRange);
                continue;
            }

            if (showroomId != null) {
                if (variantCapacity != null && variantCapacity == 0) {
                    bookedSlots.add(slotRange);
                    continue;
                }

                List<LichHenLaiThu> overlappingShowroom = dayActiveBookings.stream()
                        .filter(lh -> lh.getShowroom() != null && showroomId.equals(lh.getShowroom().getId()))
                        .filter(lh -> isOverlapping(lh.getThoiGianHen(), resolveDuration(lh), slotStart, DEFAULT_DURATION_MINUTES))
                        .toList();

                if (overlappingShowroom.size() >= showroomCapacity) {
                    bookedSlots.add(slotRange);
                    continue;
                }

                if (variantId != null && variantCapacity != null) {
                    long overlappingVariant = overlappingShowroom.stream()
                            .filter(lh -> lh.getPhienBanXe() != null && variantId.equals(lh.getPhienBanXe().getId()))
                            .count();
                    if (overlappingVariant >= variantCapacity) {
                        bookedSlots.add(slotRange);
                    }
                }
            } else if (variantId != null) {
                boolean variantBusy = dayActiveBookings.stream()
                        .filter(lh -> lh.getPhienBanXe() != null && variantId.equals(lh.getPhienBanXe().getId()))
                        .anyMatch(lh -> isOverlapping(lh.getThoiGianHen(), resolveDuration(lh), slotStart, DEFAULT_DURATION_MINUTES));
                if (variantBusy) {
                    bookedSlots.add(slotRange);
                }
            }
        }

        return bookedSlots;
    }

    public int resolveVariantCapacityAtShowroom(List<XeDemo> showroomDemos, Long variantId) {
        if (showroomDemos == null || variantId == null) {
            return 1;
        }
        List<XeDemo> variantDemos = showroomDemos.stream()
                .filter(d -> d.getPhienBanXe() != null && variantId.equals(d.getPhienBanXe().getId()))
                .toList();
        if (variantDemos.isEmpty()) {
            // No dedicated demo records configured yet for this variant at this showroom -> allow 1 slot subject to showroom cap
            return 1;
        }
        return (int) variantDemos.stream()
                .filter(d -> d.isDangHoatDong() && d.getTrangThai() != TrangThaiXeDemo.BAO_DUONG)
                .count();
    }

    public int resolveShowroomConcurrentCapacity(List<XeDemo> showroomDemos) {
        if (showroomDemos == null || showroomDemos.isEmpty()) {
            return DEFAULT_SHOWROOM_CONCURRENT_SLOTS;
        }
        return (int) showroomDemos.stream()
                .filter(d -> d.isDangHoatDong() && d.getTrangThai() != TrangThaiXeDemo.BAO_DUONG)
                .count();
    }

    private LocalTime parseSlotStart(String slotRange) {
        if (slotRange == null || !slotRange.contains(" - ")) {
            return null;
        }
        try {
            return LocalTime.parse(slotRange.split(" - ")[0].trim(), HOUR_FMT);
        } catch (Exception e) {
            return null;
        }
    }
}
