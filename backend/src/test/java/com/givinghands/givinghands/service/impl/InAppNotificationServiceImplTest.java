package com.givinghands.givinghands.service.impl;

import com.givinghands.givinghands.dto.NotificationResponseDTO;
import com.givinghands.givinghands.entity.Notification;
import com.givinghands.givinghands.entity.User;
import com.givinghands.givinghands.notification.EmailTemplateName;
import com.givinghands.givinghands.notification.NotificationEventType;
import com.givinghands.givinghands.notification.NotificationRecipient;
import com.givinghands.givinghands.notification.NotificationRequest;
import com.givinghands.givinghands.notification.TemplateContext;
import com.givinghands.givinghands.repository.NotificationRepository;
import com.givinghands.givinghands.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** MR-17: in-platform notification storage, ownership and unread count (no database). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InAppNotificationServiceImplTest {

    @Mock NotificationRepository notificationRepository;
    @Mock UserRepository userRepository;

    @InjectMocks InAppNotificationServiceImpl service;

    private User sara;
    private User omar;

    @BeforeEach
    void setUp() {
        sara = user(1L, "sara@example.com");
        omar = user(2L, "omar@example.com");
        when(userRepository.findByEmail("sara@example.com")).thenReturn(Optional.of(sara));
        when(userRepository.findByEmail("omar@example.com")).thenReturn(Optional.of(omar));
    }

    private static User user(Long id, String email) {
        User u = new User();
        u.setId(id);
        u.setEmail(email);
        u.setName(email);
        u.setRole("USER");
        return u;
    }

    private static NotificationRequest donationRequest(String email) {
        TemplateContext ctx = new TemplateContext()
                .put("campaignTitle", "Clean Water")
                .put("campaignId", 5L)
                .put("amount", 250.0);
        return new NotificationRequest(NotificationEventType.USER_DONATION_SUBMITTED,
                EmailTemplateName.USER_DONATION_SUBMITTED, new NotificationRecipient(email, "x"), ctx);
    }

    @Test
    void deliver_storesUnreadNotificationForTheRecipientWithCampaignLink() {
        service.deliver(donationRequest("sara@example.com"));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        Notification saved = captor.getValue();
        assertEquals(1L, saved.getUserId());
        assertEquals("USER_DONATION_SUBMITTED", saved.getType());
        assertEquals("Donation recorded", saved.getTitle());
        assertTrue(saved.getMessage().contains("250.00"));
        assertTrue(saved.getMessage().contains("Clean Water"));
        assertEquals(5L, saved.getCampaignId());
        assertFalse(saved.isRead());
        assertNotNull(saved.getCreatedAt());
    }

    @Test
    void deliver_unknownRecipient_savesNothing() {
        service.deliver(donationRequest("nobody@example.com"));
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void deliver_missingRecipientEmail_savesNothing() {
        service.deliver(donationRequest(" "));
        service.deliver(null);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void compose_hasTitleAndMessageForEveryEventType() {
        for (NotificationEventType type : NotificationEventType.values()) {
            String[] text = InAppNotificationServiceImpl.compose(type, Map.of());
            assertFalse(text[0].isBlank(), "title for " + type);
            assertFalse(text[1].isBlank(), "message for " + type);
        }
    }

    @Test
    void markAsRead_ownNotification_marksItRead() {
        Notification n = notification(10L, 1L, false);
        when(notificationRepository.findByIdAndUserId(10L, 1L)).thenReturn(Optional.of(n));

        assertTrue(service.markAsRead("sara@example.com", 10L));
        assertTrue(n.isRead());
        verify(notificationRepository).save(n);
    }

    @Test
    void markAsRead_anotherUsersNotification_isRefusedAndNotChanged() {
        // notification 10 belongs to Sara (user 1); Omar (user 2) asks for it
        when(notificationRepository.findByIdAndUserId(10L, 2L)).thenReturn(Optional.empty());

        assertFalse(service.markAsRead("omar@example.com", 10L));
        verify(notificationRepository).findByIdAndUserId(10L, 2L);
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAllAsRead_usesTheCallersOwnId() {
        when(notificationRepository.markAllReadByUserId(2L)).thenReturn(3);

        assertEquals(3, service.markAllAsRead("omar@example.com"));
        verify(notificationRepository).markAllReadByUserId(2L);
        verify(notificationRepository, never()).markAllReadByUserId(1L);
    }

    @Test
    void getNotifications_returnsOnlyWhatTheRepositoryReturnsForTheCaller() {
        when(notificationRepository.findTop50ByUserIdOrderByCreatedAtDescIdDesc(1L))
                .thenReturn(List.of(notification(10L, 1L, false)));

        List<NotificationResponseDTO> list = service.getNotifications("sara@example.com");
        assertEquals(1, list.size());
        assertEquals(10L, list.get(0).id());
        assertFalse(list.get(0).read());
        verify(notificationRepository, never()).findTop50ByUserIdOrderByCreatedAtDescIdDesc(2L);
    }

    @Test
    void unreadCount_dropsAfterReadingOne() {
        List<Notification> store = new ArrayList<>(List.of(
                notification(1L, 1L, false), notification(2L, 1L, false), notification(3L, 2L, false)));
        when(notificationRepository.countByUserIdAndIsReadFalse(anyLong())).thenAnswer(inv -> {
            Long uid = inv.getArgument(0);
            return store.stream().filter(n -> n.getUserId().equals(uid) && !n.isRead()).count();
        });
        when(notificationRepository.findByIdAndUserId(anyLong(), anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            Long uid = inv.getArgument(1);
            return store.stream().filter(n -> n.getId().equals(id) && n.getUserId().equals(uid)).findFirst();
        });

        assertEquals(2L, service.getUnreadCount("sara@example.com"));
        assertTrue(service.markAsRead("sara@example.com", 1L));
        assertEquals(1L, service.getUnreadCount("sara@example.com"));
        assertEquals(1L, service.getUnreadCount("omar@example.com")); // other user unchanged
    }

    private static Notification notification(Long id, Long userId, boolean read) {
        Notification n = new Notification();
        n.setId(id);
        n.setUserId(userId);
        n.setType("USER_DONATION_SUBMITTED");
        n.setTitle("t");
        n.setMessage("m");
        n.setRead(read);
        return n;
    }
}
