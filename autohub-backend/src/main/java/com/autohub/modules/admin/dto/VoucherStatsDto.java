package com.autohub.modules.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VoucherStatsDto {
    private long totalVouchers;
    private long activeVouchers;
    private long pausedVouchers;
    private long expiredVouchers;
}
