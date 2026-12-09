package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.dto.NotificationResponseDTO;
import com.givinghands.givinghands.entity.Notification;
import com.givinghands.givinghands.entity.User;
import com.givinghands.givinghands.notification.NotificationEventType;
import com.givinghands.givinghands.notification.NotificationRequest;
import com.givinghands.givinghands.repository.NotificationRepository;
import com.givinghands.givinghands.repository.UserRepository;
import com.givinghands.givinghands.service.InAppNotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Service
public class InAppNotificationServiceImpl implements InAppNotificationService {

    private static final Logger log = LoggerFactory.getLogger(InAppNotificationServiceImpl.class);

    static final String CAMPAIGN_ID_KEY = "campaignId";

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;

    public InAppNotificationServiceImpl(NotificationRepository notificationRepository,
                                        UserRepository userRepository) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
    }

    /**
     * Runs in its own transaction so the notification row is committed independently of the
     * caller. The observer listener only calls this after the business transaction committed.
     */
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void deliver(NotificationRequest request) {
        if (request == null || request.eventType() == null || request.recipient() == null
                || request.recipient().email() == null || request.recipient().email().isBlank()) {
            log.warn("Skipping in-app notification — request or recipient email is missing");
            return;
        }

        Optional<User> recipient = userRepository.findByEmail(request.recipient().email());
        if (recipient.isEmpty()) {
            log.warn("Skipping in-app notification — no user with email {}", request.recipient().email());
            return;
        }

        Map<String, Object> ctx = request.context() != null ? request.context().asMap() : Map.of();
        String[] text = compose(request.eventType(), ctx);

        Notification n = new Notification();
        n.setUserId(recipient.get().getId());
        n.setType(request.eventType().name());
        n.setTitle(truncate(text[0], 200));
        n.setMessage(truncate(text[1], 1000));
        n.setCampaignId(toLong(ctx.get(CAMPAIGN_ID_KEY)));
        n.setRead(false);
        n.setCreatedAt(LocalDateTime.now());
        notificationRepository.save(n);
        log.info("Stored in-app notification. type={}, userId={}", n.getType(), n.getUserId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponseDTO> getNotifications(String userEmail) {
        return findUserId(userEmail)
                .map(id -> notificationRepository.findTop50ByUserIdOrderByCreatedAtDescIdDesc(id).stream()
                        .map(this::toDto)
                        .toList())
                .orElse(List.of());
    }

    @Override
    @Transactional(readOnly = true)
    public long getUnreadCount(String userEmail) {
        return findUserId(userEmail)
                .map(notificationRepository::countByUserIdAndIsReadFalse)
                .orElse(0L);
    }

    @Override
    @Transactional
    public boolean markAsRead(String userEmail, Long notificationId) {
        Optional<Long> userId = findUserId(userEmail);
        if (userId.isEmpty() || notificationId == null) {
            return false;
        }
        Optional<Notification> found = notificationRepository.findByIdAndUserId(notificationId, userId.get());
        if (found.isEmpty()) {
            return false;
        }
        Notification n = found.get();
        if (!n.isRead()) {
            n.setRead(true);
            notificationRepository.save(n);
        }
        return true;
    }

    @Override
    @Transactional
    public int markAllAsRead(String userEmail) {
        return findUserId(userEmail)
                .map(notificationRepository::markAllReadByUserId)
                .orElse(0);
    }

    // ------------------------------------------------------------------ helpers

    private Optional<Long> findUserId(String email) {
        if (email == null || email.isBlank()) {
            return Optional.empty();
        }
        return userRepository.findByEmail(email).map(User::getId);
    }

    private NotificationResponseDTO toDto(Notification n) {
        return new NotificationResponseDTO(n.getId(), n.getType(), n.getTitle(), n.getMessage(),
                n.getCampaignId(), n.isRead(), n.getCreatedAt());
    }

    /** Builds {title, message} for an event from the values the notification services put in the context. */
    static String[] compose(NotificationEventType type, Map<String, Object> ctx) {
        String campaign = str(ctx, "campaignTitle", "a campaign");
        return switch (type) {
            case NEWSLETTER_CAMPAIGN_APPROVED_ACTIVE -> new String[]{
                    "New campaign is live", "\"" + campaign + "\" is now live. Take a look and support it."};
            case NEWSLETTER_CAMPAIGN_GOAL_REACHED -> new String[]{
                    "Campaign goal reached", "\"" + campaign + "\" has reached its fundraising goal."};
            case NEWSLETTER_NEW_VOLUNTEER_OPPORTUNITIES_AVAILABLE -> new String[]{
                    "Volunteers needed", "\"" + campaign + "\" is accepting volunteer applications."};
            case ORG_VOLUNTEER_APPLIED -> new String[]{
                    "New volunteer application",
                    str(ctx, "volunteerName", "A volunteer") + " applied to volunteer for \"" + campaign + "\"."};
            case ORG_CAMPAIGN_APPROVED -> new String[]{
                    "Campaign approved", "Your campaign \"" + campaign + "\" was approved and is now active."};
            case ORG_CAMPAIGN_REJECTED -> new String[]{
                    "Campaign rejected", "Your campaign \"" + campaign + "\" was rejected by the admin."};
            case USER_DONATION_SUBMITTED -> new String[]{
                    "Donation recorded",
                    "Your donation of " + amount(ctx.get("amount")) + " to \"" + campaign + "\" was recorded."};
            case USER_VOLUNTEER_APPROVED -> new String[]{
                    "Volunteer application accepted",
                    "Your application to volunteer for \"" + campaign + "\" was accepted."};
            case USER_VOLUNTEER_REJECTED -> new String[]{
                    "Volunteer application rejected",
                    "Your application to volunteer for \"" + campaign + "\" was rejected."};
            case ADMIN_CAMPAIGN_GOAL_REACHED -> new String[]{
                    "Campaign reached its goal", "\"" + campaign + "\" reached its fundraising goal."};
            case ADMIN_NEW_CAMPAIGN_REQUEST -> new String[]{
                    "Campaign waiting for approval",
                    str(ctx, "orgName", "An organization") + " submitted \"" + campaign + "\" for approval."};
            case ADMIN_NEW_ORG_REGISTERED -> new String[]{
                    "New organization registered",
                    str(ctx, "orgName", "An organization") + " registered on the platform."};
            case ORG_REGISTRATION_WELCOME -> new String[]{
                    "Welcome to GivingHands", "Thank you for registering your organization on GivingHands."};
            case ORG_WELCOME_APPROVED -> new String[]{
                    "Welcome to GivingHands",
                    "Your organization account has been approved. You can sign in and start using the platform."};
        };
    }

    private static String str(Map<String, Object> ctx, String key, String fallback) {
        Object v = ctx.get(key);
        return (v == null || v.toString().isBlank()) ? fallback : v.toString();
    }

    private static String amount(Object v) {
        if (v instanceof Number num) {
            return String.format(Locale.US, "%.2f", num.doubleValue());
        }
        return v == null ? "your amount" : v.toString();
    }

    private static Long toLong(Object v) {
        return v instanceof Number num ? num.longValue() : null;
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max);
    }
}
