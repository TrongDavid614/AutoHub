package com.autohub.modules.staff.service;

import com.autohub.common.exception.AppException;
import com.autohub.core.enums.TrangThaiTaiKhoan;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.showroom.entity.LichTrucNhanVien;
import com.autohub.core.showroom.entity.Showroom;
import com.autohub.core.showroom.entity.YeuCauDoiCa;
import com.autohub.core.showroom.repository.LichTrucNhanVienRepository;
import com.autohub.core.showroom.repository.YeuCauDoiCaRepository;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.admin.dto.CreateSwapRequestDto;
import com.autohub.modules.admin.dto.ShiftSwapRequestDto;
import com.autohub.modules.staff.dto.StaffCreateSwapRequestDto;
import com.autohub.modules.staff.dto.StaffShiftCardDto;
import com.autohub.modules.staff.dto.StaffSwapOptionsDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ShiftSwapService {

    private static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String SHIFT_CODE = "CA_HANH_CHINH";
    private static final String SHIFT_LABEL = "Ca Hành Chính (08:00 - 17:30)";
    private static final String SHIFT_HOURS = "08:00 - 17:30";

    private final YeuCauDoiCaRepository yeuCauDoiCaRepository;
    private final LichTrucNhanVienRepository lichTrucRepository;
    private final NguoiDungRepository nguoiDungRepository;
    private final StaffScheduleRealtimeService realtimeService;

    @Transactional(readOnly = true)
    public StaffSwapOptionsDto getSwapOptionsForStaff(NguoiDung currentUser) {
        if (currentUser == null) {
            throw new AppException("Không xác định được nhân sự đang đăng nhập");
        }

        Showroom showroom = currentUser.getShowroom();
        if (showroom == null || showroom.getId() == null) {
            return StaffSwapOptionsDto.builder()
                    .showroomId(null)
                    .showroomName("Chưa phân công showroom")
                    .mySwappableShifts(List.of())
                    .myOccupiedDates(List.of())
                    .colleagues(List.of())
                    .mySwapRequests(List.of())
                    .build();
        }

        Long showroomId = showroom.getId();
        LocalDate tomorrow = LocalDate.now(VN_ZONE).plusDays(1);

        List<LichTrucNhanVien> futureShowroomShifts = lichTrucRepository
                .findByShowroomIdAndNgayTrucGreaterThanEqualOrderByNgayTrucAsc(showroomId, tomorrow);

        Map<Long, List<String>> occupiedDatesByStaff = new HashMap<>();
        for (LichTrucNhanVien s : futureShowroomShifts) {
            if (s.getNhanVien() != null && s.getNgayTruc() != null) {
                occupiedDatesByStaff
                        .computeIfAbsent(s.getNhanVien().getId(), k -> new ArrayList<>())
                        .add(s.getNgayTruc().toString());
            }
        }

        List<StaffShiftCardDto> mySwappableShifts = futureShowroomShifts.stream()
                .filter(s -> s.getNhanVien() != null && Objects.equals(s.getNhanVien().getId(), currentUser.getId()))
                .filter(this::isShiftEligibleForSwap)
                .map(s -> toSimpleShiftCard(s, true))
                .collect(Collectors.toList());

        List<NguoiDung> showroomColleagues = nguoiDungRepository.findAll().stream()
                .filter(u -> !u.isDeleted())
                .filter(u -> u.getVaiTro() == VaiTroNguoiDung.ROLE_STAFF)
                .filter(u -> u.getTrangThaiTaiKhoan() == null || u.getTrangThaiTaiKhoan() == TrangThaiTaiKhoan.HOAT_DONG)
                .filter(u -> !Objects.equals(u.getId(), currentUser.getId()))
                .filter(u -> u.getShowroom() != null && Objects.equals(u.getShowroom().getId(), showroomId))
                .sorted(Comparator.comparing(NguoiDung::getId))
                .toList();

        List<StaffSwapOptionsDto.ColleagueSwapOptionDto> colleagueDtos = showroomColleagues.stream()
                .map(col -> {
                    List<StaffShiftCardDto> colSwappable = futureShowroomShifts.stream()
                            .filter(s -> s.getNhanVien() != null && Objects.equals(s.getNhanVien().getId(), col.getId()))
                            .filter(this::isShiftEligibleForSwap)
                            .map(s -> toSimpleShiftCard(s, false))
                            .collect(Collectors.toList());

                    List<String> colOccupied = occupiedDatesByStaff
                            .getOrDefault(col.getId(), List.of())
                            .stream()
                            .distinct()
                            .sorted()
                            .collect(Collectors.toList());

                    return StaffSwapOptionsDto.ColleagueSwapOptionDto.builder()
                            .id(col.getId())
                            .staffCode(formatStaffCode(col))
                            .fullName(col.getHoTen())
                            .phone(col.getSoDienThoai())
                            .swappableShifts(colSwappable)
                            .occupiedDates(colOccupied)
                            .build();
                })
                .collect(Collectors.toList());

        List<String> myOccupiedDates = occupiedDatesByStaff
                .getOrDefault(currentUser.getId(), List.of())
                .stream()
                .distinct()
                .sorted()
                .collect(Collectors.toList());

        List<ShiftSwapRequestDto> myRequests = yeuCauDoiCaRepository
                .findByNguoiYeuCauIdOrNguoiDoiIdOrderByNgayTaoDesc(currentUser.getId(), currentUser.getId())
                .stream()
                .filter(r -> r.getShowroom() != null && Objects.equals(r.getShowroom().getId(), showroomId))
                .map(this::toSwapDto)
                .collect(Collectors.toList());

        return StaffSwapOptionsDto.builder()
                .showroomId(showroomId)
                .showroomName(showroom.getTenShowroom())
                .mySwappableShifts(mySwappableShifts)
                .myOccupiedDates(myOccupiedDates)
                .colleagues(colleagueDtos)
                .mySwapRequests(myRequests)
                .build();
    }

    @Transactional
    public ShiftSwapRequestDto createStaffSwapRequest(NguoiDung currentUser, StaffCreateSwapRequestDto req) {
        if (currentUser == null) {
            throw new AppException("Không xác định được nhân sự đang đăng nhập");
        }
        return createSwapRequestInternal(
                currentUser,
                req.getRequesterScheduleId(),
                req.getTargetStaffId(),
                req.getTargetScheduleId(),
                req.getReason()
        );
    }

    @Transactional
    public ShiftSwapRequestDto createAdminSwapRequest(CreateSwapRequestDto req) {
        NguoiDung requester = nguoiDungRepository.findById(req.getRequesterId())
                .orElseThrow(() -> new AppException("Không tìm thấy nhân viên yêu cầu ID: " + req.getRequesterId()));
        return createSwapRequestInternal(
                requester,
                req.getRequesterScheduleId(),
                req.getTargetStaffId(),
                req.getTargetScheduleId(),
                req.getReason()
        );
    }

    @Transactional(readOnly = true)
    public List<ShiftSwapRequestDto> getSwapRequestsForAdmin(Long showroomId) {
        List<YeuCauDoiCa> list = (showroomId != null && showroomId > 0)
                ? yeuCauDoiCaRepository.findByShowroomIdOrderByNgayTaoDesc(showroomId)
                : yeuCauDoiCaRepository.findAllByOrderByNgayTaoDesc();

        return list.stream()
                .sorted(Comparator
                        .comparingInt((YeuCauDoiCa r) -> "PENDING".equalsIgnoreCase(r.getTrangThai()) ? 0 : 1)
                        .thenComparing(YeuCauDoiCa::getNgayTao, Comparator.nullsLast(Comparator.reverseOrder())))
                .map(this::toSwapDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public int countPendingForAdmin(Long showroomId) {
        long count = (showroomId != null && showroomId > 0)
                ? yeuCauDoiCaRepository.countByShowroomIdAndTrangThai(showroomId, "PENDING")
                : yeuCauDoiCaRepository.countByTrangThai("PENDING");
        return (int) count;
    }

    @Transactional
    public ShiftSwapRequestDto approveSwapRequest(String idOrCode, NguoiDung adminUser) {
        YeuCauDoiCa entity = resolveSwapEntity(idOrCode);
        if (!"PENDING".equalsIgnoreCase(entity.getTrangThai())) {
            throw new AppException("Yêu cầu đổi ca " + entity.getMaYeuCau() + " đã được xử lý trước đó.");
        }

        LocalDate today = LocalDate.now(VN_ZONE);
        LichTrucNhanVien s1 = entity.getLichTrucHienTai();
        if (s1 == null) {
            throw new AppException("Ca trực gốc của yêu cầu " + entity.getMaYeuCau() + " không còn tồn tại.");
        }
        if (s1.getNgayTruc() == null || !s1.getNgayTruc().isAfter(today)) {
            throw new AppException("Ca trực ngày " + formatDate(s1.getNgayTruc()) + " đã đến hoặc đã qua, không thể phê duyệt đổi ca.");
        }
        if (!isShiftEligibleForSwap(s1)) {
            throw new AppException("Ca trực gốc không còn ở trạng thái Chưa nhận ca.");
        }

        NguoiDung requester = entity.getNguoiYeuCau();
        NguoiDung targetStaff = entity.getNguoiDoi();
        Long showroomId = entity.getShowroom().getId();

        if (targetStaff.getShowroom() == null || !Objects.equals(targetStaff.getShowroom().getId(), showroomId)) {
            throw new AppException("Nhân viên nhận đổi không còn thuộc cùng showroom với ca trực.");
        }

        LichTrucNhanVien s2 = entity.getLichTrucDoi();
        if (s2 != null) {
            if (s2.getNgayTruc() == null || !s2.getNgayTruc().isAfter(today)) {
                throw new AppException("Ca trực muốn đổi ngày " + formatDate(s2.getNgayTruc()) + " đã đến hoặc đã qua.");
            }
            if (!isShiftEligibleForSwap(s2)) {
                throw new AppException("Ca trực muốn đổi không còn ở trạng thái Chưa nhận ca.");
            }
            if (s1.getNgayTruc().isEqual(s2.getNgayTruc())) {
                throw new AppException("Không thể hoán đổi 2 Ca Hành Chính trong cùng một ngày.");
            }
            if (lichTrucRepository.existsByNhanVienIdAndNgayTruc(targetStaff.getId(), s1.getNgayTruc())) {
                throw new AppException("Đồng nghiệp " + targetStaff.getHoTen() + " đã có lịch trực ngày " + formatDate(s1.getNgayTruc()) + ".");
            }
            if (lichTrucRepository.existsByNhanVienIdAndNgayTruc(requester.getId(), s2.getNgayTruc())) {
                throw new AppException("Nhân viên " + requester.getHoTen() + " đã có lịch trực ngày " + formatDate(s2.getNgayTruc()) + ".");
            }

            s1.setNhanVien(targetStaff);
            s2.setNhanVien(requester);
            lichTrucRepository.save(s1);
            lichTrucRepository.save(s2);
        } else {
            if (lichTrucRepository.existsByNhanVienIdAndNgayTruc(targetStaff.getId(), s1.getNgayTruc())) {
                throw new AppException("Đồng nghiệp " + targetStaff.getHoTen() + " đã có lịch trực ngày " + formatDate(s1.getNgayTruc()) + ".");
            }
            s1.setNhanVien(targetStaff);
            lichTrucRepository.save(s1);
        }

        entity.setTrangThai("APPROVED");
        entity.setNguoiDuyet(adminUser);
        entity.setNgayDuyet(LocalDateTime.now(VN_ZONE));
        YeuCauDoiCa saved = yeuCauDoiCaRepository.save(entity);

        realtimeService.broadcast("SWAP_APPROVED", showroomId, saved.getId());
        return toSwapDto(saved);
    }

    @Transactional
    public ShiftSwapRequestDto rejectSwapRequest(String idOrCode, NguoiDung adminUser) {
        YeuCauDoiCa entity = resolveSwapEntity(idOrCode);
        if (!"PENDING".equalsIgnoreCase(entity.getTrangThai())) {
            throw new AppException("Yêu cầu đổi ca " + entity.getMaYeuCau() + " đã được xử lý trước đó.");
        }

        entity.setTrangThai("REJECTED");
        entity.setNguoiDuyet(adminUser);
        entity.setNgayDuyet(LocalDateTime.now(VN_ZONE));
        YeuCauDoiCa saved = yeuCauDoiCaRepository.save(entity);

        Long showroomId = saved.getShowroom() != null ? saved.getShowroom().getId() : null;
        realtimeService.broadcast("SWAP_REJECTED", showroomId, saved.getId());
        return toSwapDto(saved);
    }

    @Transactional
    public void detachDeletedSchedule(Long scheduleId) {
        List<YeuCauDoiCa> related = yeuCauDoiCaRepository.findByLichTrucHienTaiIdOrLichTrucDoiId(scheduleId, scheduleId);
        if (related.isEmpty()) return;

        for (YeuCauDoiCa item : related) {
            if (item.getLichTrucHienTai() != null && Objects.equals(item.getLichTrucHienTai().getId(), scheduleId)) {
                item.setLichTrucHienTai(null);
            }
            if (item.getLichTrucDoi() != null && Objects.equals(item.getLichTrucDoi().getId(), scheduleId)) {
                item.setLichTrucDoi(null);
            }
            if ("PENDING".equalsIgnoreCase(item.getTrangThai())) {
                item.setTrangThai("REJECTED");
                item.setNgayDuyet(LocalDateTime.now(VN_ZONE));
            }
        }
        yeuCauDoiCaRepository.saveAll(related);
    }

    private ShiftSwapRequestDto createSwapRequestInternal(
            NguoiDung requester,
            Long requesterScheduleId,
            Long targetStaffId,
            Long targetScheduleId,
            String rawReason
    ) {
        String reason = rawReason != null ? rawReason.trim() : "";
        if (reason.isEmpty()) {
            throw new AppException("Vui lòng nhập lý do xin đổi ca");
        }
        if (reason.length() > 500) {
            reason = reason.substring(0, 500);
        }

        LichTrucNhanVien myShift = lichTrucRepository.findById(requesterScheduleId)
                .orElseThrow(() -> new AppException("Không tìm thấy ca trực hiện tại ID: " + requesterScheduleId));

        if (myShift.getNhanVien() == null || !Objects.equals(myShift.getNhanVien().getId(), requester.getId())) {
            throw new AppException("Bạn chỉ được yêu cầu đổi ca trực được phân công cho chính mình.");
        }

        Showroom showroom = myShift.getShowroom();
        if (showroom == null || requester.getShowroom() == null
                || !Objects.equals(showroom.getId(), requester.getShowroom().getId())) {
            throw new AppException("Ca trực không khớp với chi nhánh showroom của bạn.");
        }

        LocalDate today = LocalDate.now(VN_ZONE);
        if (myShift.getNgayTruc() == null || !myShift.getNgayTruc().isAfter(today)) {
            throw new AppException("Chỉ được gửi yêu cầu đổi ca từ ngày mai (" + today.plusDays(1).format(DATE_FMT) + ") trở đi.");
        }
        if (!isShiftEligibleForSwap(myShift)) {
            throw new AppException("Ca trực này không còn ở trạng thái Chưa nhận ca.");
        }

        if (yeuCauDoiCaRepository.existsByLichTrucHienTaiIdAndTrangThai(myShift.getId(), "PENDING")) {
            throw new AppException("Ca trực ngày " + formatDate(myShift.getNgayTruc()) + " đang có một yêu cầu đổi ca chờ Admin duyệt.");
        }

        NguoiDung targetStaff = nguoiDungRepository.findById(targetStaffId)
                .orElseThrow(() -> new AppException("Không tìm thấy nhân viên được chọn để đổi ca."));

        if (targetStaff.isDeleted() || targetStaff.getVaiTro() != VaiTroNguoiDung.ROLE_STAFF) {
            throw new AppException("Nhân viên được chọn không hợp lệ.");
        }
        if (Objects.equals(targetStaff.getId(), requester.getId())) {
            throw new AppException("Bạn không thể đổi ca với chính mình.");
        }
        if (targetStaff.getShowroom() == null || !Objects.equals(targetStaff.getShowroom().getId(), showroom.getId())) {
            throw new AppException("Chỉ được phép đổi ca với nhân viên thuộc cùng chi nhánh " + showroom.getTenShowroom() + ".");
        }

        LichTrucNhanVien targetShift = null;
        LocalDate targetDate = myShift.getNgayTruc();

        if (targetScheduleId != null) {
            targetShift = lichTrucRepository.findById(targetScheduleId)
                    .orElseThrow(() -> new AppException("Không tìm thấy ca trực muốn đổi ID: " + targetScheduleId));

            if (targetShift.getNhanVien() == null || !Objects.equals(targetShift.getNhanVien().getId(), targetStaff.getId())) {
                throw new AppException("Ca trực được chọn không thuộc về đồng nghiệp " + targetStaff.getHoTen() + ".");
            }
            if (targetShift.getShowroom() == null || !Objects.equals(targetShift.getShowroom().getId(), showroom.getId())) {
                throw new AppException("Ca trực muốn đổi phải thuộc cùng chi nhánh " + showroom.getTenShowroom() + ".");
            }
            if (targetShift.getNgayTruc() == null || !targetShift.getNgayTruc().isAfter(today)) {
                throw new AppException("Chỉ được đổi sang ca từ ngày mai trở đi.");
            }
            if (!isShiftEligibleForSwap(targetShift)) {
                throw new AppException("Ca trực muốn đổi của đồng nghiệp không còn ở trạng thái Chưa nhận ca.");
            }
            if (targetShift.getNgayTruc().isEqual(myShift.getNgayTruc())) {
                throw new AppException("Hai ca cùng vào ngày " + formatDate(myShift.getNgayTruc()) + " (đều là Ca Hành Chính), vui lòng chọn một ngày khác.");
            }
            if (lichTrucRepository.existsByNhanVienIdAndNgayTruc(targetStaff.getId(), myShift.getNgayTruc())) {
                throw new AppException("Đồng nghiệp " + targetStaff.getHoTen() + " đã có Ca Hành Chính vào ngày " + formatDate(myShift.getNgayTruc()) + ".");
            }
            if (lichTrucRepository.existsByNhanVienIdAndNgayTruc(requester.getId(), targetShift.getNgayTruc())) {
                throw new AppException("Bạn đã có Ca Hành Chính vào ngày " + formatDate(targetShift.getNgayTruc()) + ", không thể hoán đổi sang ngày này.");
            }
            if (yeuCauDoiCaRepository.existsByLichTrucDoiIdAndTrangThai(targetShift.getId(), "PENDING")
                    || yeuCauDoiCaRepository.existsByLichTrucHienTaiIdAndTrangThai(targetShift.getId(), "PENDING")) {
                throw new AppException("Ca trực ngày " + formatDate(targetShift.getNgayTruc()) + " của đồng nghiệp đang nằm trong một yêu cầu đổi ca khác.");
            }
            targetDate = targetShift.getNgayTruc();
        } else {
            if (lichTrucRepository.existsByNhanVienIdAndNgayTruc(targetStaff.getId(), myShift.getNgayTruc())) {
                throw new AppException("Đồng nghiệp " + targetStaff.getHoTen() + " đã có Ca Hành Chính vào ngày " + formatDate(myShift.getNgayTruc()) + ", vui lòng chọn người khác đang trống lịch hoặc chọn đổi chéo ca khác.");
            }
        }

        YeuCauDoiCa entity = YeuCauDoiCa.builder()
                .maYeuCau("SW-TMP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .showroom(showroom)
                .nguoiYeuCau(requester)
                .lichTrucHienTai(myShift)
                .ngayHienTai(myShift.getNgayTruc())
                .caHienTai(SHIFT_CODE)
                .nguoiDoi(targetStaff)
                .lichTrucDoi(targetShift)
                .ngayDoi(targetDate)
                .caDoi(SHIFT_CODE)
                .lyDo(reason)
                .trangThai("PENDING")
                .ngayTao(LocalDateTime.now(VN_ZONE))
                .build();

        YeuCauDoiCa saved = yeuCauDoiCaRepository.save(entity);
        saved.setMaYeuCau("SW-" + String.format("%03d", saved.getId()));
        saved = yeuCauDoiCaRepository.save(saved);

        realtimeService.broadcast("SWAP_CREATED", showroom.getId(), saved.getId());
        return toSwapDto(saved);
    }

    private YeuCauDoiCa resolveSwapEntity(String idOrCode) {
        if (idOrCode == null || idOrCode.isBlank()) {
            throw new AppException("Mã yêu cầu đổi ca không hợp lệ");
        }
        Optional<YeuCauDoiCa> byCode = yeuCauDoiCaRepository.findByMaYeuCau(idOrCode.trim());
        if (byCode.isPresent()) {
            return byCode.get();
        }
        try {
            long numericId = Long.parseLong(idOrCode.replaceAll("[^0-9]", ""));
            return yeuCauDoiCaRepository.findById(numericId)
                    .orElseThrow(() -> new AppException("Không tìm thấy yêu cầu đổi ca: " + idOrCode));
        } catch (NumberFormatException ex) {
            throw new AppException("Không tìm thấy yêu cầu đổi ca: " + idOrCode);
        }
    }

    private boolean isShiftEligibleForSwap(LichTrucNhanVien shift) {
        return shift.getGioCheckIn() == null
                && (shift.getTrangThai() == null || "CHUA_NHAN_CA".equalsIgnoreCase(shift.getTrangThai()));
    }

    private ShiftSwapRequestDto toSwapDto(YeuCauDoiCa entity) {
        boolean twoWay = entity.getLichTrucDoi() != null || !Objects.equals(entity.getNgayHienTai(), entity.getNgayDoi());
        NguoiDung req = entity.getNguoiYeuCau();
        NguoiDung tgt = entity.getNguoiDoi();
        Showroom sr = entity.getShowroom();

        return ShiftSwapRequestDto.builder()
                .id(entity.getMaYeuCau())
                .numericId(entity.getId())
                .showroomId(sr != null ? sr.getId() : null)
                .showroomName(sr != null ? sr.getTenShowroom() : "-")
                .requesterId(req != null ? req.getId() : null)
                .requesterName(req != null ? req.getHoTen() : "-")
                .requesterCode(formatStaffCode(req))
                .requesterScheduleId(entity.getLichTrucHienTai() != null ? entity.getLichTrucHienTai().getId() : null)
                .currentDate(formatDate(entity.getNgayHienTai()))
                .currentShift(SHIFT_LABEL)
                .targetStaffId(tgt != null ? tgt.getId() : null)
                .targetStaffName(tgt != null ? tgt.getHoTen() : "-")
                .targetStaffCode(formatStaffCode(tgt))
                .targetScheduleId(entity.getLichTrucDoi() != null ? entity.getLichTrucDoi().getId() : null)
                .targetDate(formatDate(entity.getNgayDoi()))
                .targetShift(twoWay ? SHIFT_LABEL : "Nhờ trực thay • " + SHIFT_LABEL)
                .swapMode(twoWay ? "SWAP_TWO_WAY" : "TRANSFER_ONE_WAY")
                .reason(entity.getLyDo())
                .status(entity.getTrangThai())
                .createdAt(entity.getNgayTao())
                .decidedAt(entity.getNgayDuyet())
                .build();
    }

    private StaffShiftCardDto toSimpleShiftCard(LichTrucNhanVien entity, boolean isMine) {
        NguoiDung staff = entity.getNhanVien();
        int dayOfWeek = entity.getNgayTruc() != null ? entity.getNgayTruc().getDayOfWeek().getValue() - 1 : 0;
        return StaffShiftCardDto.builder()
                .id(entity.getId())
                .staffId(staff != null ? staff.getId() : null)
                .staffCode(formatStaffCode(staff))
                .staffName(staff != null ? staff.getHoTen() : "-")
                .showroomId(entity.getShowroom() != null ? entity.getShowroom().getId() : null)
                .showroomName(entity.getShowroom() != null ? entity.getShowroom().getTenShowroom() : "-")
                .ngayTruc(entity.getNgayTruc())
                .dateString(formatDate(entity.getNgayTruc()))
                .dayOfWeek(dayOfWeek)
                .dayLabel(getDayLabel(dayOfWeek))
                .caTruc(SHIFT_CODE)
                .shiftLabel(SHIFT_LABEL)
                .shiftHours(SHIFT_HOURS)
                .specificTask(entity.getGhiChu() != null && !entity.getGhiChu().isBlank()
                        ? entity.getGhiChu()
                        : "Trực vận hành showroom & tư vấn bán hàng")
                .status("CHUA_NHAN_CA")
                .lateMinutes(0)
                .isMine(isMine)
                .isToday(false)
                .canCheckIn(false)
                .canCheckOut(false)
                .build();
    }

    private String formatStaffCode(NguoiDung user) {
        if (user == null || user.getId() == null) return "STF-000";
        return "STF-" + String.format("%03d", user.getId());
    }

    private String formatDate(LocalDate d) {
        return d != null ? d.format(DATE_FMT) : "-";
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
