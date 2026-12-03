package com.autohub.modules.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminShiftWorkSummaryDto {
    private Long scheduleId;
    private Long staffId;
    private String staffName;
    private String staffCode;
    private String dateString;
    private String status;
    private String checkInTime;
    private String checkOutTime;
    private Integer lateMinutes;
    private Long actualWorkMinutes;
    private String checkoutNote;

    // Real DB performance telemetry on that shift date
    private long consultationsLogged;
    private long consultationsAssigned;
    private long refundsReviewed;
    private long showroomTestDrivesTotal;
    private long showroomTestDrivesCompleted;
}
