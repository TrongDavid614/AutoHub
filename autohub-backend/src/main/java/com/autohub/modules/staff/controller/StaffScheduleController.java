package com.autohub.modules.staff.controller;

import com.autohub.common.dto.ApiResponse;
import com.autohub.common.exception.AppException;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.showroom.entity.LichTrucNhanVien;
import com.autohub.core.showroom.repository.LichTrucNhanVienRepository;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.admin.dto.ShiftSwapRequestDto;
import com.autohub.modules.staff.dto.ShiftCheckOutRequestDto;
import com.autohub.modules.staff.dto.StaffCreateSwapRequestDto;
import com.autohub.modules.staff.dto.StaffScheduleDetailDto;
import com.autohub.modules.staff.dto.StaffScheduleDto;
import com.autohub.modules.staff.dto.StaffShiftCardDto;
import com.autohub.modules.staff.dto.StaffSwapOptionsDto;
import com.autohub.modules.staff.dto.StaffWeeklyScheduleResponseDto;
import com.autohub.modules.staff.service.ShiftSwapService;
import com.autohub.modules.staff.service.StaffScheduleRealtimeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/staff/schedules")
@PreAuthorize("hasAnyRole('STAFF', 'ADMIN')")
@RequiredArgsConstructor
public class StaffScheduleController {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter VN_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter ISO_DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    public static final String STANDARD_SHIFT_CODE = "CA_HANH_CHINH";
    public static final String STANDARD_SHIFT_LABEL = "Ca Hành Chính (08:00 - 17:30)";
    public static final String STANDARD_SHIFT_HOURS = "08:00 - 17:30";
    public static final LocalTime SHIFT_OPEN_CHECKIN_TIME = LocalTime.of(7, 0, 0);
    public static final LocalTime SHIFT_START_TIME = LocalTime.of(8, 0, 0);
    public static final LocalTime SHIFT_END_TIME = LocalTime.of(17, 30, 0);

    private final LichTrucNhanVienRepository lichTrucRepository;
    private final NguoiDungRepository nguoiDungRepository;
    private final StaffScheduleRealtimeService realtimeService;
    private final ShiftSwapService shiftSwapService;

    @GetMapping("/swap-options")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<StaffSwapOptionsDto>> getSwapOptions(Authentication authentication) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        StaffSwapOptionsDto options = shiftSwapService.getSwapOptionsForStaff(currentUser);
        return ResponseEntity.ok(ApiResponse.ok(options, "Tải dữ liệu đổi ca thuộc showroom thành công"));
    }

    @PostMapping("/swap-requests")
    public ResponseEntity<ApiResponse<ShiftSwapRequestDto>> createSwapRequest(
            @Valid @RequestBody StaffCreateSwapRequestDto request,
            Authentication authentication
    ) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        ShiftSwapRequestDto created = shiftSwapService.createStaffSwapRequest(currentUser, request);
        return ResponseEntity.ok(ApiResponse.ok(created, "Đã gửi yêu cầu đổi ca tới Admin chi nhánh thành công"));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamScheduleUpdates() {
        return realtimeService.subscribe();
    }

    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<List<StaffScheduleDto>>> getStaffSchedules(Authentication authentication) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        LocalDate today = LocalDate.now(VN_ZONE);

        List<LichTrucNhanVien> schedules = fetchShowroomSchedulesFromDate(currentUser, today);

        List<StaffScheduleDto> result = schedules.stream()
                .map(s -> StaffScheduleDto.builder()
                        .staffCode(formatStaffCode(s.getNhanVien()))
                        .shift(STANDARD_SHIFT_LABEL + " (" + (s.getNgayTruc() != null ? s.getNgayTruc().format(VN_DATE_FMT) : "-") + ")")
                        .assignedShowroom(s.getShowroom() != null ? s.getShowroom().getTenShowroom() : "-")
                        .build())
                .collect(Collectors.toList());

        return ResponseEntity.ok(ApiResponse.ok(result, "Lấy lịch phân ca hành chính từ SQL Server thành công"));
    }

    @GetMapping("/weekly")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<StaffWeeklyScheduleResponseDto>> getWeeklySchedules(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart,
            Authentication authentication
    ) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        if (currentUser == null) {
            throw new AppException("Không xác định được nhân sự đang đăng nhập");
        }

        LocalDateTime nowVn = LocalDateTime.now(VN_ZONE);
        LocalDate today = nowVn.toLocalDate();
        LocalDate currentMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        Long showroomId = currentUser.getShowroom() != null ? currentUser.getShowroom().getId() : null;
        String showroomName = currentUser.getShowroom() != null
                ? currentUser.getShowroom().getTenShowroom()
                : "Toàn Hệ Thống Showroom";

        // Chỉ các tuần trước tuần hiện tại mà có lịch mới được phép xem
        List<LocalDate> pastDates = showroomId != null
                ? lichTrucRepository.findDistinctPastDatesByShowroom(showroomId, currentMonday)
                : lichTrucRepository.findDistinctPastDatesAll(currentMonday);

        Set<String> availablePastWeekSet = new LinkedHashSet<>();
        for (LocalDate d : pastDates) {
            LocalDate pastMonday = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            availablePastWeekSet.add(pastMonday.toString());
        }
        List<String> availablePastWeekStarts = List.copyOf(availablePastWeekSet);

        LocalDate targetMonday = (weekStart != null)
                ? weekStart.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                : currentMonday;

        // Nếu người dùng yêu cầu tuần quá khứ không có lịch thì đưa về tuần hiện tại
        if (targetMonday.isBefore(currentMonday) && !availablePastWeekSet.contains(targetMonday.toString())) {
            targetMonday = currentMonday;
        }
        LocalDate targetSunday = targetMonday.plusDays(6);

        List<LichTrucNhanVien> weekEntities = (showroomId != null)
                ? lichTrucRepository.findByShowroomIdAndNgayTrucBetweenOrderByNgayTrucAsc(showroomId, targetMonday, targetSunday)
                : lichTrucRepository.findByNgayTrucBetweenOrderByNgayTrucAsc(targetMonday, targetSunday);

        List<StaffShiftCardDto> weekShifts = weekEntities.stream()
                .sorted(Comparator.comparing(LichTrucNhanVien::getNgayTruc)
                        .thenComparing(l -> Objects.equals(l.getNhanVien().getId(), currentUser.getId()) ? 0 : 1)
                        .thenComparing(LichTrucNhanVien::getId))
                .map(entity -> toCardDto(entity, currentUser, nowVn))
                .collect(Collectors.toList());

        // Lịch sắp tới lần lượt từ hôm nay đến các ngày trong tuần, trong tháng
        List<LichTrucNhanVien> upcomingEntities = fetchShowroomSchedulesFromDate(currentUser, today);
        List<StaffShiftCardDto> upcomingShifts = upcomingEntities.stream()
                .map(entity -> toCardDto(entity, currentUser, nowVn))
                .collect(Collectors.toList());

        // Lịch sử ca trực (các ca đã qua ngày hoặc đã Check-out / Vắng mặt), sắp xếp mới nhất trước
        List<LichTrucNhanVien> allShowroomShiftsDesc = (showroomId != null)
                ? lichTrucRepository.findByShowroomIdOrderByNgayTrucDescIdDesc(showroomId)
                : lichTrucRepository.findAllByOrderByNgayTrucDescIdDesc();

        List<StaffShiftCardDto> shiftHistory = allShowroomShiftsDesc.stream()
                .map(entity -> toCardDto(entity, currentUser, nowVn))
                .filter(card -> card.getNgayTruc() != null && (
                        card.getNgayTruc().isBefore(today)
                        || "HOAN_THANH".equals(card.getStatus())
                        || "HOAN_THANH_TRE".equals(card.getStatus())
                        || "VANG_MAT".equals(card.getStatus())
                ))
                .collect(Collectors.toList());

        // Ca trực hôm nay của chính nhân viên đang đăng nhập
        StaffShiftCardDto todayShift = upcomingEntities.stream()
                .filter(e -> today.equals(e.getNgayTruc()))
                .filter(e -> e.getNhanVien() != null && Objects.equals(e.getNhanVien().getId(), currentUser.getId()))
                .findFirst()
                .map(e -> toCardDto(e, currentUser, nowVn))
                .orElse(null);

        StaffWeeklyScheduleResponseDto response = StaffWeeklyScheduleResponseDto.builder()
                .serverNow(nowVn.format(ISO_DT_FMT))
                .todayIso(today.toString())
                .currentWeekStart(currentMonday.toString())
                .selectedWeekStart(targetMonday.toString())
                .selectedWeekEnd(targetSunday.toString())
                .showroomId(showroomId)
                .showroomName(showroomName)
                .todayShift(todayShift)
                .weekShifts(weekShifts)
                .upcomingShifts(upcomingShifts)
                .shiftHistory(shiftHistory)
                .availablePastWeekStarts(availablePastWeekStarts)
                .build();

        return ResponseEntity.ok(ApiResponse.ok(response, "Tải lịch phân công ca hành chính theo tuần thành công"));
    }

    @PostMapping("/{id}/check-in")
    @Transactional
    public ResponseEntity<ApiResponse<StaffShiftCardDto>> checkInShift(
            @PathVariable Long id,
            Authentication authentication
    ) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        if (currentUser == null) {
            throw new AppException("Không xác định được nhân sự đang đăng nhập");
        }

        LichTrucNhanVien shift = lichTrucRepository.findById(id)
                .orElseThrow(() -> new AppException("Không tìm thấy ca trực ID: " + id));

        if (shift.getNhanVien() == null || !Objects.equals(shift.getNhanVien().getId(), currentUser.getId())) {
            throw new AppException("Bạn chỉ được Check-in cho ca trực được phân công của chính mình");
        }

        LocalDateTime nowVn = LocalDateTime.now(VN_ZONE);
        LocalDate today = nowVn.toLocalDate();
        LocalTime nowTime = nowVn.toLocalTime();

        if (!today.equals(shift.getNgayTruc())) {
            throw new AppException("Chỉ có thể Check-in vào đúng ngày trực ("
                    + shift.getNgayTruc().format(VN_DATE_FMT) + ")");
        }

        if (shift.getGioCheckIn() != null || !"CHUA_NHAN_CA".equalsIgnoreCase(shift.getTrangThai())) {
            throw new AppException("Ca trực này đã được Check-in hoặc đã kết thúc");
        }

        if (nowTime.isBefore(SHIFT_OPEN_CHECKIN_TIME)) {
            throw new AppException("Chưa đến giờ vào ca. Cổng Check-in chỉ mở từ 07:00 sáng.");
        }

        if (!nowTime.isBefore(SHIFT_END_TIME)) {
            throw new AppException("Đã quá giờ kết thúc Ca Hành Chính (17:30), không thể Check-in");
        }

        int lateMinutes = 0;
        if (nowTime.isAfter(SHIFT_START_TIME)) {
            long secondsLate = Duration.between(SHIFT_START_TIME, nowTime).getSeconds();
            lateMinutes = (int) Math.max(1, (secondsLate + 59) / 60);
        }

        shift.setGioCheckIn(nowVn);
        shift.setSoPhutTre(lateMinutes);
        shift.setTrangThai("DANG_TRUC");
        LichTrucNhanVien saved = lichTrucRepository.save(shift);
        realtimeService.broadcast("CHECK_OUT", saved.getShowroom() != null ? saved.getShowroom().getId() : null, saved.getId());
        realtimeService.broadcast("CHECK_IN", saved.getShowroom() != null ? saved.getShowroom().getId() : null, saved.getId());

        String message = lateMinutes > 0
                ? String.format("Check-in thành công lúc %s (Đi trễ %d phút)", nowTime.format(TIME_FMT), lateMinutes)
                : String.format("Check-in đúng giờ lúc %s — Chúc bạn một ca làm việc hiệu quả!", nowTime.format(TIME_FMT));

        return ResponseEntity.ok(ApiResponse.ok(toCardDto(saved, currentUser, nowVn), message));
    }

    @PostMapping("/{id}/check-out")
    @Transactional
    public ResponseEntity<ApiResponse<StaffShiftCardDto>> checkOutShift(
            @PathVariable Long id,
            @RequestBody(required = false) ShiftCheckOutRequestDto payload,
            Authentication authentication
    ) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        if (currentUser == null) {
            throw new AppException("Không xác định được nhân sự đang đăng nhập");
        }

        LichTrucNhanVien shift = lichTrucRepository.findById(id)
                .orElseThrow(() -> new AppException("Không tìm thấy ca trực ID: " + id));

        if (shift.getNhanVien() == null || !Objects.equals(shift.getNhanVien().getId(), currentUser.getId())) {
            throw new AppException("Bạn chỉ được Check-out cho ca trực của chính mình");
        }

        if (!"DANG_TRUC".equalsIgnoreCase(shift.getTrangThai()) || shift.getGioCheckIn() == null) {
            throw new AppException("Bạn cần Check-in nhận ca trước khi thực hiện Check-out");
        }

        if (shift.getGioCheckOut() != null) {
            throw new AppException("Ca trực này đã được Check-out trước đó");
        }

        LocalDateTime nowVn = LocalDateTime.now(VN_ZONE);
        LocalDate today = nowVn.toLocalDate();
        LocalTime nowTime = nowVn.toLocalTime();

        if (today.equals(shift.getNgayTruc()) && nowTime.isBefore(SHIFT_END_TIME)) {
            long minsLeft = Math.max(1, (Duration.between(nowTime, SHIFT_END_TIME).getSeconds() + 59) / 60);
            throw new AppException("Chưa đến giờ hoàn thành ca Hành Chính (17:30). Còn " + minsLeft + " phút nữa.");
        }

        int lateMinutes = shift.getSoPhutTre() != null ? shift.getSoPhutTre() : 0;
        String finalStatus = lateMinutes > 0 ? "HOAN_THANH_TRE" : "HOAN_THANH";

        String note = payload != null && payload.getWorkNote() != null ? payload.getWorkNote().trim() : null;
        if (note != null && note.length() > 500) {
            note = note.substring(0, 500);
        }

        shift.setGioCheckOut(nowVn);
        shift.setTrangThai(finalStatus);
        if (note != null && !note.isEmpty()) {
            shift.setGhiChuKetCa(note);
        }

        LichTrucNhanVien saved = lichTrucRepository.save(shift);
        realtimeService.broadcast("CHECK_OUT", saved.getShowroom() != null ? saved.getShowroom().getId() : null, saved.getId());
        String msg = lateMinutes > 0
                ? String.format("Check-out hoàn tất lúc %s (Trạng thái: Hoàn thành_trễ %d phút)", nowTime.format(TIME_FMT), lateMinutes)
                : String.format("Check-out hoàn tất ca Hành Chính lúc %s!", nowTime.format(TIME_FMT));

        return ResponseEntity.ok(ApiResponse.ok(toCardDto(saved, currentUser, nowVn), msg));
    }

    @GetMapping("/{staffCode}")
    @Transactional(readOnly = true)
    public ResponseEntity<ApiResponse<StaffScheduleDetailDto>> getStaffDetailSchedule(@PathVariable String staffCode) {
        Long staffId = parseStaffId(staffCode);
        LocalDate today = LocalDate.now(VN_ZONE);
        List<LichTrucNhanVien> items = staffId != null
                ? lichTrucRepository.findByNhanVienId(staffId)
                : List.of();

        List<String> tasks = items.stream()
                .filter(s -> s.getNgayTruc() != null && !s.getNgayTruc().isBefore(today))
                .sorted(Comparator.comparing(LichTrucNhanVien::getNgayTruc))
                .map(s -> {
                    String dateStr = s.getNgayTruc().format(VN_DATE_FMT);
                    String note = (s.getGhiChu() != null && !s.getGhiChu().isBlank()) ? " - " + s.getGhiChu() : "";
                    return dateStr + " | " + STANDARD_SHIFT_LABEL + note;
                })
                .collect(Collectors.toList());

        return ResponseEntity.ok(ApiResponse.ok(
                StaffScheduleDetailDto.builder()
                        .staffCode(staffCode)
                        .tasks(tasks)
                        .build(),
                "Lấy chi tiết lịch làm việc của nhân viên " + staffCode + " thành công"
        ));
    }

    private List<LichTrucNhanVien> fetchShowroomSchedulesFromDate(NguoiDung currentUser, LocalDate fromDate) {
        if (currentUser != null && currentUser.getShowroom() != null) {
            Long srId = currentUser.getShowroom().getId();
            return lichTrucRepository.findByShowroomIdAndNgayTrucGreaterThanEqualOrderByNgayTrucAsc(srId, fromDate);
        }
        return lichTrucRepository.findByNgayTrucGreaterThanEqualOrderByNgayTrucAsc(fromDate);
    }

    private StaffShiftCardDto toCardDto(LichTrucNhanVien entity, NguoiDung currentUser, LocalDateTime nowVn) {
        LocalDate today = nowVn.toLocalDate();
        LocalTime nowTime = nowVn.toLocalTime();
        NguoiDung staff = entity.getNhanVien();

        boolean isMine = staff != null && Objects.equals(staff.getId(), currentUser.getId());
        boolean isToday = entity.getNgayTruc() != null && entity.getNgayTruc().isEqual(today);
        String effectiveStatus = resolveEffectiveStatus(entity, today, nowTime);

        boolean canCheckIn = false;
        String checkInReason = null;
        if (isMine && isToday && "CHUA_NHAN_CA".equals(effectiveStatus)) {
            if (nowTime.isBefore(SHIFT_OPEN_CHECKIN_TIME)) {
                checkInReason = "Chưa đến giờ vào ca (Mở Check-in từ 07:00)";
            } else if (!nowTime.isBefore(SHIFT_END_TIME)) {
                checkInReason = "Đã quá giờ làm việc ca Hành Chính (17:30)";
            } else {
                canCheckIn = true;
            }
        } else if (isMine && !isToday && "CHUA_NHAN_CA".equals(effectiveStatus)) {
            checkInReason = "Chỉ được Check-in đúng ngày trực " + (entity.getNgayTruc() != null ? entity.getNgayTruc().format(VN_DATE_FMT) : "");
        }

        boolean canCheckOut = false;
        String checkOutReason = null;
        if (isMine && "DANG_TRUC".equals(effectiveStatus)) {
            if (isToday && nowTime.isBefore(SHIFT_END_TIME)) {
                checkOutReason = "Nút Check-out mở lúc 17:30 khi kết thúc ca Hành Chính";
            } else {
                canCheckOut = true;
            }
        }

        Long workMinutes = null;
        if (entity.getGioCheckIn() != null) {
            LocalDateTime endBoundary = entity.getGioCheckOut() != null ? entity.getGioCheckOut() : nowVn;
            workMinutes = Math.max(0L, Duration.between(entity.getGioCheckIn(), endBoundary).toMinutes());
        }

        int dayOfWeek = entity.getNgayTruc() != null ? entity.getNgayTruc().getDayOfWeek().getValue() - 1 : 0;

        return StaffShiftCardDto.builder()
                .id(entity.getId())
                .staffId(staff != null ? staff.getId() : null)
                .staffCode(formatStaffCode(staff))
                .staffName(staff != null ? staff.getHoTen() : "Chưa chỉ định")
                .showroomId(entity.getShowroom() != null ? entity.getShowroom().getId() : null)
                .showroomName(entity.getShowroom() != null ? entity.getShowroom().getTenShowroom() : "-")
                .ngayTruc(entity.getNgayTruc())
                .dateString(entity.getNgayTruc() != null ? entity.getNgayTruc().format(VN_DATE_FMT) : "-")
                .dayOfWeek(dayOfWeek)
                .dayLabel(getDayLabel(dayOfWeek))
                .caTruc(STANDARD_SHIFT_CODE)
                .shiftLabel(STANDARD_SHIFT_LABEL)
                .shiftHours(STANDARD_SHIFT_HOURS)
                .specificTask(entity.getGhiChu() != null && !entity.getGhiChu().isBlank()
                        ? entity.getGhiChu()
                        : "Trực vận hành showroom & tư vấn bán hàng")
                .status(effectiveStatus)
                .checkInTime(entity.getGioCheckIn() != null ? entity.getGioCheckIn().format(TIME_FMT) : null)
                .checkOutTime(entity.getGioCheckOut() != null ? entity.getGioCheckOut().format(TIME_FMT) : null)
                .lateMinutes(entity.getSoPhutTre() != null ? entity.getSoPhutTre() : 0)
                .checkoutNote(entity.getGhiChuKetCa())
                .actualWorkMinutes(workMinutes)
                .isMine(isMine)
                .isToday(isToday)
                .canCheckIn(canCheckIn)
                .checkInDisabledReason(checkInReason)
                .canCheckOut(canCheckOut)
                .checkOutDisabledReason(checkOutReason)
                .build();
    }

    private String resolveEffectiveStatus(LichTrucNhanVien entity, LocalDate today, LocalTime nowTime) {
        String dbStatus = entity.getTrangThai();
        if (dbStatus == null || dbStatus.isBlank() || "CHUA_NHAN_CA".equalsIgnoreCase(dbStatus)) {
            if (entity.getNgayTruc() != null) {
                if (entity.getNgayTruc().isBefore(today)) {
                    return "VANG_MAT";
                }
                if (entity.getNgayTruc().isEqual(today) && !nowTime.isBefore(SHIFT_END_TIME)) {
                    return "VANG_MAT";
                }
            }
            return "CHUA_NHAN_CA";
        }
        return dbStatus.toUpperCase();
    }

    private NguoiDung resolveCurrentUser(Authentication authentication) {
        if (authentication != null && authentication.getName() != null) {
            Optional<NguoiDung> found = nguoiDungRepository.findByEmail(authentication.getName());
            if (found.isPresent()) {
                return found.get();
            }
        }
        return nguoiDungRepository.findAll().stream()
                .filter(u -> !u.isDeleted() && u.getVaiTro() == VaiTroNguoiDung.ROLE_STAFF)
                .min(Comparator.comparing(NguoiDung::getId))
                .orElse(null);
    }

    private String formatStaffCode(NguoiDung user) {
        if (user == null || user.getId() == null) return "STF-000";
        return "STF-" + String.format("%03d", user.getId());
    }

    private Long parseStaffId(String staffCode) {
        if (staffCode == null) return null;
        String digits = staffCode.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return null;
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String getDayLabel(int dayOfWeek) {
        return switch (dayOfWeek) {
            case 0 -> "Thứ Hai";
            case 1 -> "Thứ Ba";
            case 2 -> "Thứ Tư";
            case 3 -> "Thứ Năm";
            case 4 -> "Thứ Sáu";
            case 5 -> "Thứ Bảy";
            case 6 -> "Chủ Nhật";
            default -> "Thứ Hai";
        };
    }
}
