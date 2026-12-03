package com.autohub.modules.staff.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffCreateSwapRequestDto {

    @NotNull(message = "Vui lòng chọn ca trực hiện tại muốn đổi")
    private Long requesterScheduleId;

    @NotNull(message = "Vui lòng chọn nhân viên cùng showroom để đổi ca")
    private Long targetStaffId;

    private Long targetScheduleId;

    @NotBlank(message = "Vui lòng nhập lý do xin đổi ca")
    @Size(max = 500, message = "Lý do xin đổi ca không vượt quá 500 ký tự")
    private String reason;
}
