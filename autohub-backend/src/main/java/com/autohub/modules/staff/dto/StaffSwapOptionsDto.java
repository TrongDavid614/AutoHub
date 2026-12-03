package com.autohub.modules.staff.dto;

import com.autohub.modules.admin.dto.ShiftSwapRequestDto;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffSwapOptionsDto {
    private Long showroomId;
    private String showroomName;
    private List<StaffShiftCardDto> mySwappableShifts;
    private List<String> myOccupiedDates;
    private List<ColleagueSwapOptionDto> colleagues;
    private List<ShiftSwapRequestDto> mySwapRequests;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ColleagueSwapOptionDto {
        private Long id;
        private String staffCode;
        private String fullName;
        private String phone;
        private List<StaffShiftCardDto> swappableShifts;
        private List<String> occupiedDates;
    }
}
