package com.autohub.modules.staff.service;

import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.entity.YeuCauDoiTra;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.accessory.repository.YeuCauDoiTraRepository;
import com.autohub.core.deposit.entity.PhieuDatCoc;
import com.autohub.core.deposit.entity.YeuCauHoanCoc;
import com.autohub.core.deposit.repository.PhieuDatCocRepository;
import com.autohub.core.deposit.repository.YeuCauHoanCocRepository;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.entity.YeuCauTuVan;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.engagement.repository.YeuCauTuVanRepository;
import com.autohub.core.enums.TrangThaiDoiTra;
import com.autohub.core.enums.TrangThaiDonHang;
import com.autohub.core.enums.TrangThaiHoanCoc;
import com.autohub.core.enums.TrangThaiLichHen;
import com.autohub.core.enums.TrangThaiPhieuCoc;
import com.autohub.core.enums.TrangThaiXeDemo;
import com.autohub.core.enums.TrangThaiYeuCauTuVan;
import com.autohub.core.enums.VaiTroNguoiDung;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.core.user.entity.NguoiDung;
import com.autohub.core.user.repository.NguoiDungRepository;
import com.autohub.modules.staff.dto.StaffNotificationItemDto;
import com.autohub.modules.staff.dto.StaffNotificationsResponseDto;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class StaffNotificationService {

    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter ISO_OFFSET_FMT = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private static final DateTimeFormatter VN_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter VN_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final Pattern END_HOUR_PATTERN = Pattern.compile("(\\d{1,2}):(\\d{2})(?!.*\\d{1,2}:\\d{2})");

    public enum NotificationCategory {
        DEPOSIT,
        REFUND,
        CONSULTATION,
        TEST_DRIVE,
        FULFILLMENT,
        RETURN,
        FLEET
    }

    private final PhieuDatCocRepository depositRepository;
    private final YeuCauHoanCocRepository refundRepository;
    private final YeuCauTuVanRepository consultationRepository;
    private final LichHenLaiThuRepository testDriveRepository;
    private final DonHangPhuKienRepository orderRepository;
    private final YeuCauDoiTraRepository returnRepository;
    private final XeDemoRepository xeDemoRepository;
    private final NguoiDungRepository nguoiDungRepository;

    @Value("${autohub.notifications.deposit-expiry-warning-hours:6}")
    private int depositExpiryWarningHours;

    @Value("${autohub.notifications.test-drive-upcoming-hours:2}")
    private int testDriveUpcomingHours;

    @Value("${autohub.notifications.demo-maintenance-warning-days:7}")
    private int demoMaintenanceWarningDays;

    @Value("${autohub.notifications.demo-odo-milestone-km:10000}")
    private int demoOdoMilestoneKm;

    @Value("${autohub.notifications.demo-odo-warning-km:500}")
    private int demoOdoWarningKm;

    @Value("${autohub.notifications.max-items:20}")
    private int maxItems;

    @Transactional(readOnly = true)
    public StaffNotificationsResponseDto buildNotifications(Authentication authentication, String requestedCategories) {
        NguoiDung currentUser = resolveCurrentUser(authentication);
        Set<NotificationCategory> allowedCategories = resolveAllowedCategories(currentUser, requestedCategories);

        ZonedDateTime nowZoned = ZonedDateTime.now(VN_ZONE);
        LocalDateTime nowVn = nowZoned.toLocalDateTime();
        LocalDate todayVn = nowZoned.toLocalDate();

        Map<String, CandidateNotification> dedupedByObject = new LinkedHashMap<>();

        if (allowedCategories.contains(NotificationCategory.DEPOSIT)) {
            collectDepositNotifications(nowVn, dedupedByObject);
        }
        if (allowedCategories.contains(NotificationCategory.REFUND)) {
            collectRefundNotifications(dedupedByObject);
        }
        if (allowedCategories.contains(NotificationCategory.CONSULTATION)) {
            collectConsultationNotifications(nowVn, todayVn, dedupedByObject);
        }
        if (allowedCategories.contains(NotificationCategory.TEST_DRIVE)) {
            collectTestDriveNotifications(nowVn, todayVn, dedupedByObject);
        }
        if (allowedCategories.contains(NotificationCategory.FULFILLMENT)) {
            collectOrderNotifications(dedupedByObject);
        }
        if (allowedCategories.contains(NotificationCategory.RETURN)) {
            collectReturnNotifications(dedupedByObject);
        }
        if (allowedCategories.contains(NotificationCategory.FLEET)) {
            collectFleetNotifications(todayVn, dedupedByObject);
        }

        List<CandidateNotification> sorted = dedupedByObject.values().stream()
                .sorted(Comparator
                        .comparingInt(CandidateNotification::groupRank)
                        .thenComparingInt(CandidateNotification::priorityRank)
                        .thenComparing(CandidateNotification::dueAt, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(CandidateNotification::createdAt, Comparator.nullsLast(Comparator.reverseOrder()))
                        .thenComparing(c -> c.dto().getId()))
                .toList();

        long totalCount = sorted.size();
        long urgentCount = sorted.stream().filter(c -> "RED".equals(c.dto().getPriorityGroup())).count();
        int limit = Math.max(1, maxItems);
        List<StaffNotificationItemDto> topItems = sorted.stream()
                .limit(limit)
                .map(CandidateNotification::dto)
                .toList();
        long remainingCount = Math.max(0, totalCount - topItems.size());

        String etag = computeEtag(totalCount, urgentCount, topItems);

        return StaffNotificationsResponseDto.builder()
                .count(totalCount)
                .urgentCount(urgentCount)
                .remainingCount(remainingCount)
                .items(topItems)
                .allowedCategories(allowedCategories.stream().map(Enum::name).toList())
                .etag(etag)
                .generatedAt(nowZoned.format(ISO_OFFSET_FMT))
                .build();
    }

    private NguoiDung resolveCurrentUser(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated() || authentication.getName() == null) {
            return null;
        }
        return nguoiDungRepository.findByEmail(authentication.getName()).orElse(null);
    }

    /**
     * Centralizes backend RBAC category filtering.
     * Current schema defines ROLE_ADMIN and ROLE_STAFF (no department sub-roles yet),
     * so both operational staff and admins receive all operational categories by default,
     * while supporting explicit scope narrowing via query parameters.
     */
    private Set<NotificationCategory> resolveAllowedCategories(NguoiDung user, String requestedCategories) {
        EnumSet<NotificationCategory> roleAllowed = EnumSet.allOf(NotificationCategory.class);
        if (user != null && user.getVaiTro() == VaiTroNguoiDung.ROLE_CUSTOMER) {
            return EnumSet.noneOf(NotificationCategory.class);
        }

        if (requestedCategories == null || requestedCategories.isBlank()) {
            return roleAllowed;
        }

        EnumSet<NotificationCategory> filtered = EnumSet.noneOf(NotificationCategory.class);
        for (String token : requestedCategories.split(",")) {
            try {
                NotificationCategory cat = NotificationCategory.valueOf(token.trim().toUpperCase());
                if (roleAllowed.contains(cat)) {
                    filtered.add(cat);
                }
            } catch (IllegalArgumentException ignored) {
                // ignore unknown filter tokens
            }
        }
        return filtered.isEmpty() ? roleAllowed : filtered;
    }

    private void collectDepositNotifications(LocalDateTime nowVn, Map<String, CandidateNotification> out) {
        LocalDateTime warningCutoff = nowVn.plusHours(Math.max(1, depositExpiryWarningHours));

        for (PhieuDatCoc d : depositRepository.findAll()) {
            if (d.getTrangThai() != TrangThaiPhieuCoc.PAID) {
                continue;
            }
            boolean needsVin = d.getXeDinhDanh() == null;
            LocalDateTime expireAt = d.getHanGiuXe();
            boolean expiring72h = expireAt != null && !expireAt.isAfter(warningCutoff);
            boolean overdue = expireAt != null && expireAt.isBefore(nowVn);

            if (!needsVin && !expiring72h) {
                continue;
            }

            String id = "DEPOSIT:" + d.getId();
            String code = d.getMaPhieuCoc() != null ? d.getMaPhieuCoc() : "#DEP-" + d.getId();
            String customerName = d.getNguoiDung() != null && d.getNguoiDung().getHoTen() != null
                    ? d.getNguoiDung().getHoTen() : "Khách hàng";
            String carModel = (d.getTonKhoXe() != null && d.getTonKhoXe().getPhienBanXe() != null)
                    ? d.getTonKhoXe().getPhienBanXe().getTenPhienBan() : "Xe AutoHub";

            String type;
            String priority;
            String badgeLabel;
            if (expiring72h && needsVin) {
                type = "DEPOSIT_EXPIRING_NEED_VIN";
                priority = "CRITICAL";
                badgeLabel = overdue ? "Quá hạn 72h • Chưa gán VIN" : "Sắp hết 72h • Chưa gán VIN";
            } else if (expiring72h) {
                type = "DEPOSIT_EXPIRING";
                priority = "CRITICAL";
                badgeLabel = overdue ? "Quá hạn 72h" : "Sắp hết 72h";
            } else {
                type = "DEPOSIT_NEED_VIN";
                priority = "HIGH";
                badgeLabel = "Chưa gán VIN";
            }

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(d.getId()))
                    .type(type)
                    .category(NotificationCategory.DEPOSIT.name())
                    .priority(priority)
                    .priorityGroup("RED")
                    .badgeLabel(badgeLabel)
                    .title("Phiếu cọc " + code)
                    .subtitle(customerName + " • " + carModel)
                    .targetPath("/staff/deposit-audit?open=" + d.getId() + "&highlight=" + d.getId())
                    .dueAt(toIsoOffset(expireAt))
                    .createdAt(toIsoOffset(d.getThoiGianThanhToan() != null ? d.getThoiGianThanhToan() : d.getNgayDatCoc()))
                    .overdue(overdue)
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(
                    dto, expireAt, d.getThoiGianThanhToan() != null ? d.getThoiGianThanhToan() : d.getNgayDatCoc()
            ));
        }
    }

    private void collectRefundNotifications(Map<String, CandidateNotification> out) {
        for (YeuCauHoanCoc r : refundRepository.findAll()) {
            if (r.getTrangThai() != TrangThaiHoanCoc.PENDING) {
                continue;
            }
            String id = "REFUND:" + r.getId();
            String depCode = r.getPhieuDatCoc() != null && r.getPhieuDatCoc().getMaPhieuCoc() != null
                    ? r.getPhieuDatCoc().getMaPhieuCoc() : "#DEP-" + r.getId();
            String customerName = r.getPhieuDatCoc() != null && r.getPhieuDatCoc().getNguoiDung() != null
                    ? r.getPhieuDatCoc().getNguoiDung().getHoTen() : "Khách hàng";

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(r.getId()))
                    .type("REFUND_PENDING")
                    .category(NotificationCategory.REFUND.name())
                    .priority("HIGH")
                    .priorityGroup("RED")
                    .badgeLabel("Chờ thẩm định hoàn cọc")
                    .title("Hồ sơ hoàn cọc " + depCode)
                    .subtitle(customerName + " • Cần kiểm tra chứng từ")
                    .targetPath("/staff/refund-dockets?open=" + r.getId() + "&highlight=" + r.getId())
                    .dueAt(toIsoOffset(r.getNgayGui() != null ? r.getNgayGui().plusHours(24) : null))
                    .createdAt(toIsoOffset(r.getNgayGui()))
                    .overdue(false)
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(
                    dto, r.getNgayGui() != null ? r.getNgayGui().plusHours(24) : null, r.getNgayGui()
            ));
        }
    }

    private void collectConsultationNotifications(LocalDateTime nowVn, LocalDate todayVn, Map<String, CandidateNotification> out) {
        for (YeuCauTuVan y : consultationRepository.findAll()) {
            if (y.getTrangThai() != TrangThaiYeuCauTuVan.PENDING) {
                continue;
            }
            String id = "LEAD:" + y.getId();
            String preferredSlot = (y.getKhungGioTiepNhan() != null && !y.getKhungGioTiepNhan().isBlank())
                    ? y.getKhungGioTiepNhan().trim() : "Giờ hành chính";
            boolean overdue = isLeadOverdue(y, nowVn, todayVn, preferredSlot);

            String customerName = y.getHoTen() != null ? y.getHoTen() : "Khách hàng";
            String carModel = y.getPhienBanXe() != null ? y.getPhienBanXe().getTenPhienBan() : "Tư vấn chung";
            LocalDateTime dueTime = resolveLeadDueTime(y, preferredSlot);

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(y.getId()))
                    .type(overdue ? "LEAD_OVERDUE" : "LEAD_PENDING")
                    .category(NotificationCategory.CONSULTATION.name())
                    .priority(overdue ? "HIGH" : "NORMAL")
                    .priorityGroup(overdue ? "RED" : "NORMAL")
                    .badgeLabel((overdue ? "Lead quá giờ hẹn • " : "Lead mới • ") + preferredSlot)
                    .title("Tư vấn: " + customerName)
                    .subtitle(carModel + (y.getSoDienThoai() != null ? " • " + y.getSoDienThoai() : ""))
                    .targetPath("/staff/consultations?open=" + y.getId() + "&highlight=" + y.getId())
                    .dueAt(toIsoOffset(dueTime))
                    .createdAt(toIsoOffset(y.getNgayGui()))
                    .overdue(overdue)
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(dto, dueTime, y.getNgayGui()));
        }
    }

    private void collectTestDriveNotifications(LocalDateTime nowVn, LocalDate todayVn, Map<String, CandidateNotification> out) {
        LocalDateTime upcomingCutoff = nowVn.plusHours(Math.max(1, testDriveUpcomingHours));

        for (LichHenLaiThu lh : testDriveRepository.findAll()) {
            if (lh.getTrangThai() != TrangThaiLichHen.PENDING && lh.getTrangThai() != TrangThaiLichHen.CONFIRMED) {
                continue;
            }
            LocalDateTime appointmentTime = lh.getThoiGianHen();
            if (appointmentTime == null || appointmentTime.toLocalDate().isBefore(todayVn)) {
                continue;
            }

            boolean isPending = lh.getTrangThai() == TrangThaiLichHen.PENDING;
            boolean isUpcomingWindow = !appointmentTime.isBefore(nowVn.minusMinutes(15))
                    && !appointmentTime.isAfter(upcomingCutoff);

            if (!isPending && !isUpcomingWindow) {
                continue;
            }

            String id = "TEST_DRIVE:" + lh.getId();
            String customerName = lh.getHoTenKhach() != null && !lh.getHoTenKhach().isBlank()
                    ? lh.getHoTenKhach()
                    : (lh.getNguoiDung() != null ? lh.getNguoiDung().getHoTen() : "Khách hàng");
            String carModel = lh.getPhienBanXe() != null ? lh.getPhienBanXe().getTenPhienBan() : "Xe Demo";
            String timeLabel = appointmentTime.format(VN_TIME_FMT) + " " + appointmentTime.format(VN_DATE_FMT);

            boolean urgent = isUpcomingWindow || !appointmentTime.isAfter(nowVn.plusHours(24));
            String badgeLabel = isPending
                    ? (isUpcomingWindow ? "Sắp tới giờ • Chưa gán xe Demo" : "Chờ xếp xe Demo")
                    : "Sắp tới giờ lái thử";

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(lh.getId()))
                    .type(isPending ? "TEST_DRIVE_PENDING" : "TEST_DRIVE_UPCOMING")
                    .category(NotificationCategory.TEST_DRIVE.name())
                    .priority(urgent ? "HIGH" : "NORMAL")
                    .priorityGroup(urgent ? "RED" : "NORMAL")
                    .badgeLabel(badgeLabel)
                    .title("Lái thử " + timeLabel)
                    .subtitle(customerName + " • " + carModel)
                    .targetPath("/staff/test-drives?open=" + lh.getId() + "&highlight=" + lh.getId())
                    .dueAt(toIsoOffset(appointmentTime))
                    .createdAt(toIsoOffset(lh.getNgayTao()))
                    .overdue(appointmentTime.isBefore(nowVn))
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(dto, appointmentTime, lh.getNgayTao()));
        }
    }

    private void collectOrderNotifications(Map<String, CandidateNotification> out) {
        for (DonHangPhuKien o : orderRepository.findAll()) {
            TrangThaiDonHang st = o.getTrangThai();
            if (st != TrangThaiDonHang.PENDING && st != TrangThaiDonHang.PAID && st != TrangThaiDonHang.PROCESSING) {
                continue;
            }
            String id = "ORDER:" + o.getId();
            String orderCode = o.getMaDonHang() != null ? o.getMaDonHang() : "#ORD-" + o.getId();
            String customerName = o.getHoTenNguoiNhan() != null ? o.getHoTenNguoiNhan() : "Khách hàng";
            boolean needPack = st == TrangThaiDonHang.PENDING || st == TrangThaiDonHang.PAID;
            String targetTab = needPack ? "NEED_PACK" : "PACKING";

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(o.getId()))
                    .type(needPack ? "ORDER_NEED_PACK" : "ORDER_PACKING")
                    .category(NotificationCategory.FULFILLMENT.name())
                    .priority(st == TrangThaiDonHang.PAID ? "HIGH" : "NORMAL")
                    .priorityGroup(st == TrangThaiDonHang.PAID ? "RED" : "NORMAL")
                    .badgeLabel(needPack ? "Chờ đóng gói" : "Đang đóng gói")
                    .title("Đơn phụ kiện " + orderCode)
                    .subtitle(customerName + (st == TrangThaiDonHang.PAID ? " • Đã thanh toán" : ""))
                    .targetPath("/staff/fulfillment?open=" + o.getId() + "&highlight=" + o.getId() + "&tab=" + targetTab)
                    .dueAt(toIsoOffset(o.getNgayDat() != null ? o.getNgayDat().plusHours(4) : null))
                    .createdAt(toIsoOffset(o.getNgayDat()))
                    .overdue(false)
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(
                    dto, o.getNgayDat() != null ? o.getNgayDat().plusHours(4) : null, o.getNgayDat()
            ));
        }
    }

    private void collectReturnNotifications(Map<String, CandidateNotification> out) {
        for (YeuCauDoiTra r : returnRepository.findAll()) {
            if (r.getTrangThai() != TrangThaiDoiTra.PENDING) {
                continue;
            }
            String id = "RETURN:" + r.getId();
            String rmaCode = "#RMA-" + String.format("%03d", r.getId());
            String customerName = r.getDonHang() != null && r.getDonHang().getHoTenNguoiNhan() != null
                    ? r.getDonHang().getHoTenNguoiNhan() : "Khách hàng";

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(r.getId()))
                    .type("RETURN_PENDING")
                    .category(NotificationCategory.RETURN.name())
                    .priority("NORMAL")
                    .priorityGroup("NORMAL")
                    .badgeLabel("Yêu cầu đổi trả")
                    .title("Đổi trả " + rmaCode)
                    .subtitle(customerName + (r.getLyDo() != null ? " • " + r.getLyDo() : ""))
                    .targetPath("/staff/returns?open=" + r.getId() + "&highlight=" + r.getId())
                    .dueAt(toIsoOffset(r.getNgayGui() != null ? r.getNgayGui().plusHours(24) : null))
                    .createdAt(toIsoOffset(r.getNgayGui()))
                    .overdue(false)
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(
                    dto, r.getNgayGui() != null ? r.getNgayGui().plusHours(24) : null, r.getNgayGui()
            ));
        }
    }

    private void collectFleetNotifications(LocalDate todayVn, Map<String, CandidateNotification> out) {
        int milestoneKm = Math.max(1000, demoOdoMilestoneKm);
        int warnKm = Math.max(100, demoOdoWarningKm);
        LocalDate warnDateCutoff = todayVn.plusDays(Math.max(1, demoMaintenanceWarningDays));

        for (XeDemo d : xeDemoRepository.findAll()) {
            if (!d.isDangHoatDong() || d.getTrangThai() == TrangThaiXeDemo.BAO_DUONG) {
                continue;
            }

            LocalDate nextDate = d.getNgayBaoDuongTiepTheo();
            boolean dateDue = nextDate != null && !nextDate.isAfter(warnDateCutoff);
            boolean dateOverdue = nextDate != null && nextDate.isBefore(todayVn);

            int odo = d.getSoOdoHienTai() != null ? d.getSoOdoHienTai() : 0;
            int remainder = odo % milestoneKm;
            int nextMilestone = odo > 0 ? ((odo / milestoneKm) + (remainder == 0 ? 0 : 1)) * milestoneKm : milestoneKm;
            int kmRemaining = odo > 0 ? (remainder == 0 ? 0 : milestoneKm - remainder) : Integer.MAX_VALUE;
            boolean odoNear = odo > 0 && kmRemaining <= warnKm;

            if (!dateDue && !odoNear) {
                continue;
            }

            String id = "FLEET:" + d.getId();
            String carName = d.getPhienBanXe() != null ? d.getPhienBanXe().getTenPhienBan() : "Xe Demo";
            boolean urgent = dateOverdue || (nextDate != null && !nextDate.isAfter(todayVn.plusDays(2))) || kmRemaining <= 200;

            String badgeLabel;
            if (dateOverdue) {
                badgeLabel = "Quá hạn bảo dưỡng";
            } else if (dateDue && odoNear) {
                badgeLabel = "Sắp bảo dưỡng • Gần mốc " + nextMilestone + " km";
            } else if (dateDue) {
                long daysLeft = ChronoUnit.DAYS.between(todayVn, nextDate);
                badgeLabel = daysLeft == 0 ? "Bảo dưỡng hôm nay" : "Bảo dưỡng trong " + daysLeft + " ngày";
            } else {
                badgeLabel = "Còn " + kmRemaining + " km tới mốc " + nextMilestone + " km";
            }

            LocalDateTime dueAt = nextDate != null ? nextDate.atTime(LocalTime.of(17, 30)) : todayVn.plusDays(3).atTime(17, 30);

            StaffNotificationItemDto dto = StaffNotificationItemDto.builder()
                    .id(id)
                    .entityId(String.valueOf(d.getId()))
                    .type("FLEET_MAINTENANCE")
                    .category(NotificationCategory.FLEET.name())
                    .priority(urgent ? "HIGH" : "NORMAL")
                    .priorityGroup(urgent ? "RED" : "NORMAL")
                    .badgeLabel(badgeLabel)
                    .title("Xe Demo " + d.getBienSo())
                    .subtitle(carName + " • ODO " + String.format("%,d", odo) + " km")
                    .targetPath("/staff/fleet-maintenance?open=" + d.getId() + "&highlight=" + d.getId())
                    .dueAt(toIsoOffset(dueAt))
                    .createdAt(null)
                    .overdue(dateOverdue)
                    .build();

            putOrKeepHigherPriority(out, id, new CandidateNotification(dto, dueAt, null));
        }
    }

    private boolean isLeadOverdue(YeuCauTuVan lead, LocalDateTime nowVn, LocalDate todayVn, String preferredSlot) {
        LocalDateTime created = lead.getNgayGui();
        if (created == null) {
            return false;
        }
        if (created.toLocalDate().isBefore(todayVn)) {
            return true;
        }
        LocalDateTime due = resolveLeadDueTime(lead, preferredSlot);
        return due != null && due.isBefore(nowVn);
    }

    private LocalDateTime resolveLeadDueTime(YeuCauTuVan lead, String preferredSlot) {
        LocalDateTime created = lead.getNgayGui();
        if (created == null) {
            return null;
        }
        if (preferredSlot != null) {
            Matcher m = END_HOUR_PATTERN.matcher(preferredSlot);
            if (m.find()) {
                try {
                    int hour = Integer.parseInt(m.group(1));
                    int min = Integer.parseInt(m.group(2));
                    if (hour >= 0 && hour <= 23 && min >= 0 && min <= 59) {
                        LocalDateTime slotEnd = created.toLocalDate().atTime(hour, min);
                        return slotEnd.isAfter(created) ? slotEnd : slotEnd.plusDays(1);
                    }
                } catch (NumberFormatException ignored) {
                    // fallback to SLA window
                }
            }
        }
        return created.plusHours(2);
    }

    private void putOrKeepHigherPriority(
            Map<String, CandidateNotification> out,
            String id,
            CandidateNotification candidate
    ) {
        CandidateNotification existing = out.get(id);
        if (existing == null || candidate.comparePriority(existing) < 0) {
            out.put(id, candidate);
        }
    }

    private String toIsoOffset(LocalDateTime dt) {
        if (dt == null) {
            return null;
        }
        return dt.atZone(VN_ZONE).format(ISO_OFFSET_FMT);
    }

    private String computeEtag(long count, long urgentCount, List<StaffNotificationItemDto> items) {
        StringBuilder sb = new StringBuilder();
        sb.append(count).append('|').append(urgentCount);
        for (StaffNotificationItemDto item : items) {
            sb.append('|').append(item.getId())
              .append(':').append(item.getType())
              .append(':').append(item.getPriority())
              .append(':').append(item.getBadgeLabel())
              .append(':').append(item.getDueAt());
        }
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(sb.toString().getBytes(StandardCharsets.UTF_8));
            return "\"" + HexFormat.of().formatHex(digest, 0, 12) + "\"";
        } catch (Exception e) {
            return "\"" + Integer.toHexString(sb.toString().hashCode()) + "\"";
        }
    }

    private record CandidateNotification(
            StaffNotificationItemDto dto,
            LocalDateTime dueAt,
            LocalDateTime createdAt
    ) {
        int groupRank() {
            return "RED".equals(dto.getPriorityGroup()) ? 0 : 1;
        }

        int priorityRank() {
            return switch (dto.getPriority()) {
                case "CRITICAL" -> 0;
                case "HIGH" -> 1;
                default -> 2;
            };
        }

        int comparePriority(CandidateNotification other) {
            int g = Integer.compare(this.groupRank(), other.groupRank());
            return g != 0 ? g : Integer.compare(this.priorityRank(), other.priorityRank());
        }
    }
}

