package com.givinghands.givinghands.dto;

import java.time.LocalDateTime;

/** Response shape of the in-platform notification endpoints (MR-17). */
public record NotificationResponseDTO(
        Long id,
        String type,
        String title,
        String message,
        Long campaignId,
        boolean read,
        LocalDateTime createdAt
) {}
