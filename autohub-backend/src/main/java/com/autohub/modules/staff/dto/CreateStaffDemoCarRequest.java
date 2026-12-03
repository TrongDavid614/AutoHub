package com.autohub.modules.staff.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateStaffDemoCarRequest {
    private String licensePlate;
    private Long carModelId;
    private String carModelName;
    private Integer currentOdo;
    private String lastMaintenanceDate;
    private String nextMaintenanceDate;
}
