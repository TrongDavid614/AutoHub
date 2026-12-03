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
public class StaffNotificationsResponseDto {
    private long count;
    private long urgentCount;
    private long remainingCount;
    private List<StaffNotificationItemDto> items;
    private List<String> allowedCategories;
    private String etag;
    private String generatedAt;
}

