package com.autohub.modules.staff.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffWeeklyScheduleResponseDto {
    private String serverNow; // ISO local datetime Asia/Ho_Chi_Minh
    private String todayIso; // yyyy-MM-dd
    private String currentWeekStart; // yyyy-MM-dd (Monday)
    private String selectedWeekStart; // yyyy-MM-dd (Monday)
    private String selectedWeekEnd; // yyyy-MM-dd (Sunday)
    private Long showroomId;
    private String showroomName;
    private StaffShiftCardDto todayShift;
    private List<StaffShiftCardDto> weekShifts;
    private List<StaffShiftCardDto> upcomingShifts;
    private List<StaffShiftCardDto> shiftHistory;
    private List<String> availablePastWeekStarts;
}
