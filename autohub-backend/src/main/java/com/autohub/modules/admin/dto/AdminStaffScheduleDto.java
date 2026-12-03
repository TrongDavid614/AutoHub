package com.autohub.modules.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminStaffScheduleDto {
    private Long id;
    private Long staffId;
    private String staffName;
    private String staffCode;
    private String staffPhone;
    private String staffAvatar;
    private String role; // SALES
    private String roleLabel; // Tư Vấn Bán Hàng
    private Long showroomId;
    private String showroomName;
    private LocalDate ngayTruc;
    private Integer dayOfWeek; // 0=Thứ 2, ..., 6=Chủ nhật
    private String dateString; // "03/12/2026"
    private String caTruc; // CA_HANH_CHINH
    private String shiftType; // FULL_DAY
    private String shiftHours; // "08:00 - 17:30"
    private String specificTask;
    private String status; // CHUA_NHAN_CA, DANG_TRUC, HOAN_THANH, HOAN_THANH_TRE, VANG_MAT
    private String checkInTime; // "07:54:12"
    private String checkOutTime; // "17:32:05"
    private Integer lateMinutes;
    private String checkoutNote;
    private Long actualWorkMinutes;
    private LocalDateTime ngayTao;
}
