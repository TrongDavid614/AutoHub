package com.autohub.modules.staff.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffShiftCardDto {
    private Long id;
    private Long staffId;
    private String staffCode;
    private String staffName;
    private Long showroomId;
    private String showroomName;
    private LocalDate ngayTruc;
    private String dateString;
    private Integer dayOfWeek; // 0 = Thứ Hai ... 6 = Chủ Nhật
    private String dayLabel;
    private String caTruc; // CA_HANH_CHINH
    private String shiftLabel;
    private String shiftHours; // 08:00 - 17:30
    private String specificTask;
    private String status; // CHUA_NHAN_CA, DANG_TRUC, HOAN_THANH, HOAN_THANH_TRE, VANG_MAT
    private String checkInTime; // HH:mm:ss
    private String checkOutTime; // HH:mm:ss
    private Integer lateMinutes;
    private String checkoutNote;
    private Long actualWorkMinutes;

    @JsonProperty("isMine")
    private boolean isMine;

    @JsonProperty("isToday")
    private boolean isToday;

    private boolean canCheckIn;
    private String checkInDisabledReason;
    private boolean canCheckOut;
    private String checkOutDisabledReason;
}
