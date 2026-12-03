package com.autohub.modules.admin.service;

import com.autohub.modules.admin.dto.*;

import java.time.LocalDate;
import java.util.List;

public interface AdminStaffScheduleService {
    List<AdminStaffScheduleDto> getSchedules(Long showroomId, LocalDate startDate, LocalDate endDate, String shiftType, String role, String keyword);
    StaffScheduleStatsDto getStats(Long showroomId, LocalDate startDate, LocalDate endDate);
    List<StaffMemberOptionDto> getStaffOptions(Long showroomId);
    AdminStaffScheduleDto createSchedule(CreateStaffScheduleRequest request);
    void deleteSchedule(Long id);
    AdminShiftWorkSummaryDto getShiftWorkSummary(Long scheduleId);
    AutoScheduleResultDto autoSchedule(AutoScheduleRequest request);
    List<ShiftSwapRequestDto> getSwapRequests(Long showroomId);
    ShiftSwapRequestDto createSwapRequest(CreateSwapRequestDto request);
    ShiftSwapRequestDto approveSwapRequest(String id, String adminEmail);
    ShiftSwapRequestDto rejectSwapRequest(String id, String adminEmail);
    byte[] exportSchedulesCsv(Long showroomId, LocalDate startDate, LocalDate endDate);
}

