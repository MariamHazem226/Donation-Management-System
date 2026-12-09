package com.givinghands.givinghands.service;

import com.givinghands.givinghands.dto.NotificationResponseDTO;
import com.givinghands.givinghands.notification.NotificationRequest;

import java.util.List;

/**
 * In-platform notification channel (MR-17). Replaces the email delivery used by the
 * four notification services; the email code itself is kept (MR-19 is deferred).
 */
public interface InAppNotificationService {

    /** Stores one notification for the user whose email is the request's recipient. */
    void deliver(NotificationRequest request);

    List<NotificationResponseDTO> getNotifications(String userEmail);

    long getUnreadCount(String userEmail);

    /** @return false when the notification does not exist or belongs to another user. */
    boolean markAsRead(String userEmail, Long notificationId);

    /** @return number of notifications that were unread and are now read. */
    int markAllAsRead(String userEmail);
}
