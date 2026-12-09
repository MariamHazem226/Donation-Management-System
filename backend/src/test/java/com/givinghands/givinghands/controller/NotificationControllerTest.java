package com.givinghands.givinghands.controller;

import com.givinghands.givinghands.dto.NotificationResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import com.givinghands.givinghands.service.InAppNotificationService;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** MR-17: the user always comes from the authenticated identity; anonymous requests get 401. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class NotificationControllerTest {

    @Mock InAppNotificationService service;
    @InjectMocks NotificationController controller;

    @BeforeEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
    }

    private static void loginAs(String email) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                email, null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    @Test
    void noAuthentication_returns401_forEveryEndpoint() {
        assertEquals(HttpStatus.UNAUTHORIZED, controller.list().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.unreadCount().getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.markRead(1L).getStatusCode());
        assertEquals(HttpStatus.UNAUTHORIZED, controller.markAllRead().getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void anonymousToken_isNotTreatedAsALoggedInUser() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));

        assertEquals(HttpStatus.UNAUTHORIZED, controller.list().getStatusCode());
        verifyNoInteractions(service);
    }

    @Test
    void list_usesThePrincipalEmail() {
        loginAs("sara@example.com");
        NotificationResponseDTO dto = new NotificationResponseDTO(
                1L, "USER_DONATION_SUBMITTED", "Donation recorded", "msg", 5L, false, LocalDateTime.now());
        when(service.getNotifications("sara@example.com")).thenReturn(List.of(dto));

        ResponseEntity<?> response = controller.list();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(List.of(dto), response.getBody());
    }

    @Test
    void unreadCount_returnsCountForThePrincipal() {
        loginAs("sara@example.com");
        when(service.getUnreadCount("sara@example.com")).thenReturn(3L);

        ResponseEntity<?> response = controller.unreadCount();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(Map.of("count", 3L), response.getBody());
    }

    @Test
    void markRead_ownNotification_returns200() {
        loginAs("sara@example.com");
        when(service.markAsRead("sara@example.com", 10L)).thenReturn(true);

        assertEquals(HttpStatus.OK, controller.markRead(10L).getStatusCode());
    }

    @Test
    void markRead_someoneElsesNotification_returns404() {
        loginAs("omar@example.com");
        when(service.markAsRead("omar@example.com", 10L)).thenReturn(false);

        assertEquals(HttpStatus.NOT_FOUND, controller.markRead(10L).getStatusCode());
    }

    @Test
    void markAllRead_returnsUpdatedCount() {
        loginAs("sara@example.com");
        when(service.markAllAsRead("sara@example.com")).thenReturn(4);

        ResponseEntity<?> response = controller.markAllRead();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(Map.of("updated", 4), response.getBody());
        verify(service).markAllAsRead("sara@example.com");
    }
}
