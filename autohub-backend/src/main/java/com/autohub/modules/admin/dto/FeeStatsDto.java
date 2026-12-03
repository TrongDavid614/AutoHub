package com.autohub.modules.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FeeStatsDto {
    private int totalProvinces;
    private int configuredProvinces;
    private Double avgRegistrationTaxRate;
    private Double evTaxRate;
    private BigDecimal kv1LicensePlateFee;
    private BigDecimal kv2LicensePlateFee;
    private List<Long> configuredProvinceIds;
}
