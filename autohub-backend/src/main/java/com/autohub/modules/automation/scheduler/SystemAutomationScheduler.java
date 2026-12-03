package com.autohub.modules.automation.scheduler;

import com.autohub.common.service.EmailService;
import com.autohub.core.accessory.entity.ChiTietDonHang;
import com.autohub.core.accessory.entity.DonHangPhuKien;
import com.autohub.core.accessory.entity.PhuKien;
import com.autohub.core.accessory.repository.ChiTietDonHangRepository;
import com.autohub.core.accessory.repository.DonHangPhuKienRepository;
import com.autohub.core.accessory.repository.PhuKienRepository;
import com.autohub.core.deposit.scheduler.DepositExpirationScheduler;
import com.autohub.core.engagement.entity.LichHenLaiThu;
import com.autohub.core.engagement.repository.LichHenLaiThuRepository;
import com.autohub.core.enums.*;
import com.autohub.core.showroom.entity.LichTrucNhanVien;
import com.autohub.core.showroom.entity.XeDemo;
import com.autohub.core.showroom.repository.LichTrucNhanVienRepository;
import com.autohub.core.showroom.repository.XeDemoRepository;
import com.autohub.modules.staff.service.StaffScheduleRealtimeService;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class SystemAutomationScheduler {

    private final DepositExpirationScheduler depositExpirationScheduler;
    private final DonHangPhuKienRepository donHangPhuKienRepository;
    private final ChiTietDonHangRepository chiTietDonHangRepository;
    private final PhuKienRepository phuKienRepository;
    private final LichHenLaiThuRepository lichHenLaiThuRepository;
    private final XeDemoRepository xeDemoRepository;
    private final LichTrucNhanVienRepository lichTrucNhanVienRepository;
    private final StaffScheduleRealtimeService staffScheduleRealtimeService;
    private final EmailService emailService;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AutomationSweepResult {
        private int expiredDeposits15m;
        private int expiredDeposits72h;
        private int cancelledAccessoryOrders;
    }

    /**
     * UC34: Tự động thu hồi suất cọc quá hạn thanh toán 15 phút, suất cọc quá 72h
     * và đơn hàng phụ kiện quá 15 phút chưa thanh toán.
     * Chạy định kỳ mỗi 2 phút.
     * Tích hợp ShedLock (Hướng 1) và xử lý ngoại lệ cô lập từng đơn (Phần 3).
     */
    @Scheduled(cron = "${autohub.scheduler.cron.order-deposit:0 */2 * * * *}")
    @SchedulerLock(name = "scanAndCancelExpiredOrdersAndDeposits", lockAtMostFor = "5m", lockAtLeastFor = "30s")
    @Transactional
    public AutomationSweepResult scanAndCancelExpiredOrdersAndDeposits() {
        LocalDateTime now = LocalDateTime.now();
        int orders15m = 0;

        // 1. Quét và giải phóng các phiếu đặt cọc quá hạn 15m và 72h (DepositExpirationScheduler)
        Integer expiredDepositsResult = depositExpirationScheduler.scanAndExpireOverdueDeposits();
        int expiredDeposits = expiredDepositsResult != null ? expiredDepositsResult : 0;

        // 2. Quét đơn hàng phụ kiện PENDING_PAYMENT quá hạn thanh toán 15 phút -> Xóa biến mất khỏi hệ thống (không để lại trạng thái đã hủy)
        List<DonHangPhuKien> pendingPaymentOrders = donHangPhuKienRepository
                .findByTrangThaiAndHanThanhToanBefore(TrangThaiDonHang.PENDING_PAYMENT, now);

        for (DonHangPhuKien order : pendingPaymentOrders) {
            try {
                // Hoàn trả số lượng tồn kho phụ kiện đã tạm trừ
                List<ChiTietDonHang> items = chiTietDonHangRepository.findByDonHangId(order.getId());
                for (ChiTietDonHang item : items) {
                    if (item.getPhuKien() != null && item.getSoLuong() != null) {
                        PhuKien pk = item.getPhuKien();
                        int currentStock = pk.getSoLuongTon() != null ? pk.getSoLuongTon() : 0;
                        pk.setSoLuongTon(currentStock + item.getSoLuong());
                        phuKienRepository.save(pk);
                    }
                }
                chiTietDonHangRepository.deleteAll(items);
                donHangPhuKienRepository.delete(order);
                orders15m++;
                log.info("[UC34] Tự động xóa vĩnh viễn đơn hàng phụ kiện quá hạn thanh toán 15 phút: #{}", order.getMaDonHang());
            } catch (Exception ex) {
                log.error("[UC34] Lỗi khi dọn dẹp đơn hàng phụ kiện quá hạn #{}: {}", order.getMaDonHang(), ex.getMessage(), ex);
            }
        }

        // 3. Dọn sạch các đơn hàng cũ đã từng bị lưu trạng thái CANCELLED do quá hạn thanh toán 15 phút
        try {
            List<DonHangPhuKien> legacyExpiredOrders = donHangPhuKienRepository.findAll().stream()
                    .filter(o -> o.getTrangThai() == TrangThaiDonHang.CANCELLED
                            && o.getGhiChuKhachHang() != null
                            && o.getGhiChuKhachHang().contains("Quá hạn thanh toán 15 phút"))
                    .collect(Collectors.toList());
            for (DonHangPhuKien order : legacyExpiredOrders) {
                try {
                    List<ChiTietDonHang> items = chiTietDonHangRepository.findByDonHangId(order.getId());
                    chiTietDonHangRepository.deleteAll(items);
                    donHangPhuKienRepository.delete(order);
                    log.info("[Cleanup] Đã dọn sạch đơn hàng cũ tự động hủy quá hạn 15m: #{}", order.getMaDonHang());
                } catch (Exception ignored) {}
            }
        } catch (Exception ex) {
            log.warn("[Cleanup] Lỗi khi quét danh sách đơn hàng cũ dọn dẹp: {}", ex.getMessage());
        }

        return AutomationSweepResult.builder()
                .expiredDeposits15m(expiredDeposits)
                .expiredDeposits72h(expiredDeposits)
                .cancelledAccessoryOrders(orders15m)
                .build();
    }

    /**
     * UC35: Tự động hủy lịch lái thử chưa xác nhận trước 12 giờ
     * Quét các lịch hẹn PENDING có thoiGianHen <= now + 12h
     * Chạy định kỳ mỗi 5 phút.
     * Tích hợp ShedLock (Hướng 1) và xử lý ngoại lệ cô lập từng lịch hẹn (Phần 3).
     */
    @Scheduled(cron = "${autohub.scheduler.cron.test-drive-expire:0 */5 * * * *}")
    @SchedulerLock(name = "scanAndCancelUnconfirmedTestDrives", lockAtMostFor = "5m", lockAtLeastFor = "1m")
    @Transactional
    public Integer scanAndCancelUnconfirmedTestDrives() {
        LocalDateTime threshold = LocalDateTime.now().plusHours(12);
        List<LichHenLaiThu> pendingList = lichHenLaiThuRepository
                .findByTrangThaiAndThoiGianHenLessThanEqual(TrangThaiLichHen.PENDING, threshold);

        int cancelledCount = 0;
        for (LichHenLaiThu testDrive : pendingList) {
            try {
                testDrive.setTrangThai(TrangThaiLichHen.EXPIRED);
                String note = "[Hệ thống tự động hủy]: Lịch hẹn chưa được nhân viên Showroom phê duyệt xác nhận trước 12 giờ.";
                testDrive.setGhiChu(testDrive.getGhiChu() != null ? note + " " + testDrive.getGhiChu() : note);

                // Nếu ca lái thử đã tạm gán xe demo, hoàn trả xe demo về SẴN SÀNG
                if (testDrive.getXeDemo() != null) {
                    XeDemo demo = testDrive.getXeDemo();
                    demo.setTrangThai(TrangThaiXeDemo.SAN_SANG);
                    xeDemoRepository.save(demo);
                }

                // Gửi email xin lỗi khách hàng và hướng dẫn đặt lại lịch hẹn khác (UC35)
                try {
                    String toEmail = (testDrive.getNguoiDung() != null) ? testDrive.getNguoiDung().getEmail() : null;
                    if (toEmail != null && !toEmail.isBlank()) {
                        String customerName = testDrive.getHoTenKhach() != null ? testDrive.getHoTenKhach() : "Quý khách";
                        String carModel = (testDrive.getPhienBanXe() != null) ? testDrive.getPhienBanXe().getTenPhienBan() : "Ô tô điện AutoHub";
                        String showroomName = (testDrive.getShowroom() != null) ? testDrive.getShowroom().getTenShowroom() : "Showroom AutoHub";
                        emailService.sendTestDriveApologyCancellationEmail(toEmail, customerName, carModel, showroomName, testDrive.getThoiGianHen());
                    }
                } catch (Exception ex) {
                    log.warn("[UC35] Lỗi gửi email xin lỗi hủy lịch hẹn #{}: {}", testDrive.getId(), ex.getMessage());
                }

                lichHenLaiThuRepository.save(testDrive);
                cancelledCount++;
                log.info("[UC35] Tự động hủy lịch lái thử #{} của khách {} do chưa duyệt trước 12h",
                        testDrive.getId(), testDrive.getHoTenKhach());
            } catch (Exception ex) {
                log.error("[UC35] Lỗi khi xử lý hủy lịch lái thử #{}: {}", testDrive.getId(), ex.getMessage(), ex);
            }
        }

        // Also expire CONFIRMED bookings that are overdue by more than 2 hours (customer no-show) and release demo car
        LocalDateTime noShowCutoff = LocalDateTime.now().minusHours(2);
        List<LichHenLaiThu> overdueConfirmed = lichHenLaiThuRepository
                .findByTrangThaiAndThoiGianHenBefore(TrangThaiLichHen.CONFIRMED, noShowCutoff);
        for (LichHenLaiThu overdue : overdueConfirmed) {
            try {
                overdue.setTrangThai(TrangThaiLichHen.EXPIRED);
                String note = "[Hệ thống tự động đóng ca]: Quá giờ hẹn hơn 2 giờ chưa hoàn tất trải nghiệm.";
                overdue.setGhiChu(overdue.getGhiChu() != null ? note + " " + overdue.getGhiChu() : note);
                if (overdue.getXeDemo() != null) {
                    XeDemo demo = overdue.getXeDemo();
                    if (demo.getTrangThai() == TrangThaiXeDemo.DANG_CHAY_THU) {
                        demo.setTrangThai(TrangThaiXeDemo.SAN_SANG);
                        xeDemoRepository.save(demo);
                    }
                }
                lichHenLaiThuRepository.save(overdue);
                cancelledCount++;
            } catch (Exception ex) {
                log.error("[UC35] Lỗi khi đóng ca quá hạn #{}: {}", overdue.getId(), ex.getMessage(), ex);
            }
        }

        return cancelledCount;
    }

    /**
     * UC36: Tự động gửi email nhắc lịch lái thử trước 24 giờ
     * Quét các lịch CONFIRMED có daGuiNhacLich = false và thoiGianHen nằm trong 24h tới
     * Chạy định kỳ mỗi 10 phút.
     * Tích hợp ShedLock (Hướng 1) và xử lý ngoại lệ cô lập từng lịch hẹn (Phần 3).
     */
    @Scheduled(cron = "${autohub.scheduler.cron.test-drive-reminder:0 */10 * * * *}")
    @SchedulerLock(name = "scanAndSendTestDriveReminders", lockAtMostFor = "8m", lockAtLeastFor = "2m")
    @Transactional
    public Integer scanAndSendTestDriveReminders() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime in24Hours = now.plusHours(24);

        List<LichHenLaiThu> upcomingAppointments = lichHenLaiThuRepository
                .findByTrangThaiAndDaGuiNhacLichFalseAndThoiGianHenBetween(
                        TrangThaiLichHen.CONFIRMED, now, in24Hours);

        int sentCount = 0;
        for (LichHenLaiThu appointment : upcomingAppointments) {
            try {
                String recipientEmail = (appointment.getNguoiDung() != null) ? appointment.getNguoiDung().getEmail() : null;

                if (recipientEmail != null && !recipientEmail.isBlank()) {
                    String customerName = appointment.getHoTenKhach() != null ? appointment.getHoTenKhach() :
                            (appointment.getNguoiDung() != null ? appointment.getNguoiDung().getHoTen() : "Quý khách");

                    String carModel = (appointment.getPhienBanXe() != null)
                            ? appointment.getPhienBanXe().getTenPhienBan()
                            : "Ô tô điện AutoHub";

                    String showroomName = (appointment.getShowroom() != null)
                            ? appointment.getShowroom().getTenShowroom()
                            : "Showroom AutoHub";

                    String showroomAddress = (appointment.getShowroom() != null)
                            ? appointment.getShowroom().getDiaChi()
                            : "";

                    boolean success = emailService.sendTestDriveReminderEmail(
                            recipientEmail,
                            customerName,
                            carModel,
                            showroomName,
                            showroomAddress,
                            appointment.getThoiGianHen()
                    );

                    if (success) {
                        appointment.setDaGuiNhacLich(true);
                        appointment.setThoiGianGuiNhac(LocalDateTime.now());
                        lichHenLaiThuRepository.save(appointment);
                        sentCount++;
                        log.info("[UC36] Đã gửi email nhắc lịch lái thử tới {} cho ca hẹn #{}", recipientEmail, appointment.getId());
                    }
                }
            } catch (Exception ex) {
                log.error("[UC36] Lỗi khi gửi email nhắc lịch lái thử #{}: {}", appointment.getId(), ex.getMessage(), ex);
            }
        }

        return sentCount;
    }

    /**
     * Tự động đối soát & chốt ca Hành Chính qua ngày mới (chạy 00:05 hàng ngày theo giờ Việt Nam):
     * - Ca quá khứ còn CHUA_NHAN_CA -> VANG_MAT
     * - Ca quá khứ còn DANG_TRUC (quên Check-out) -> tự chốt 17:30 và ghi nhận hoàn thành / hoàn thành trễ
     */
    @Scheduled(cron = "${autohub.scheduler.cron.staff-shift-reconcile:0 5 0 * * *}", zone = "Asia/Ho_Chi_Minh")
    @SchedulerLock(name = "reconcilePastStaffShifts", lockAtMostFor = "8m", lockAtLeastFor = "1m")
    @Transactional
    public int reconcilePastStaffShifts() {
        LocalDate todayVn = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        List<LichTrucNhanVien> unclosed = lichTrucNhanVienRepository
                .findByNgayTrucBeforeAndTrangThaiIn(todayVn, List.of("CHUA_NHAN_CA", "DANG_TRUC"));

        int updated = 0;
        for (LichTrucNhanVien shift : unclosed) {
            if ("CHUA_NHAN_CA".equalsIgnoreCase(shift.getTrangThai()) || shift.getGioCheckIn() == null) {
                shift.setTrangThai("VANG_MAT");
            } else {
                int late = shift.getSoPhutTre() != null ? shift.getSoPhutTre() : 0;
                shift.setGioCheckOut(shift.getNgayTruc().atTime(17, 30));
                shift.setTrangThai(late > 0 ? "HOAN_THANH_TRE" : "HOAN_THANH");
                String existingNote = shift.getGhiChuKetCa() != null ? shift.getGhiChuKetCa().trim() : "";
                String autoNote = "[Hệ thống tự chốt ca cuối ngày do nhân viên chưa bấm Check-out]";
                shift.setGhiChuKetCa(existingNote.isEmpty() ? autoNote : existingNote + " " + autoNote);
            }
            lichTrucNhanVienRepository.save(shift);
            updated++;
        }

        if (updated > 0) {
            staffScheduleRealtimeService.broadcast("SHIFT_RECONCILED", null, null);
            log.info("[StaffShiftReconcile] Đã tự động đối soát {} ca trực quá hạn trước ngày {}", updated, todayVn);
        }
        return updated;
    }
}
