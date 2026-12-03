package com.autohub.modules.staff.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffNotificationItemDto {
    private String id;
    private String entityId;
    private String type;
    private String category;
    private String priority;      // CRITICAL, HIGH, NORMAL
    private String priorityGroup; // RED, NORMAL
    private String badgeLabel;
    private String title;
    private String subtitle;
    private String targetPath;
    private String dueAt;
    private String createdAt;
    private boolean overdue;
}

