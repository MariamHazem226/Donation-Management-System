package com.givinghands.givinghands.controller;

import com.givinghands.givinghands.service.InAppNotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

/**
 * In-platform notifications (MR-17). The user always comes from the authenticated JWT identity
 * (principal = email, set by JwtAuthenticationFilter) — never from a path, body or header value.
 */
@RestController
@RequestMapping("/api/notifications")
@CrossOrigin(origins = "*")
public class NotificationController {

    private final InAppNotificationService notificationService;

    public NotificationController(InAppNotificationService notificationService) {
        this.notificationService = notificationService;
    }

    // GET /api/notifications
    @GetMapping
    public ResponseEntity<?> list() {
        Optional<String> email = currentEmail();
        if (email.isEmpty()) return unauthorized();
        return ResponseEntity.ok(notificationService.getNotifications(email.get()));
    }

    // GET /api/notifications/unread-count
    @GetMapping("/unread-count")
    public ResponseEntity<?> unreadCount() {
        Optional<String> email = currentEmail();
        if (email.isEmpty()) return unauthorized();
        return ResponseEntity.ok(Map.of("count", notificationService.getUnreadCount(email.get())));
    }

    // PUT /api/notifications/{id}/read
    @PutMapping("/{id}/read")
    public ResponseEntity<?> markRead(@PathVariable Long id) {
        Optional<String> email = currentEmail();
        if (email.isEmpty()) return unauthorized();
        boolean updated = notificationService.markAsRead(email.get(), id);
        if (!updated) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Notification not found"));
        }
        return ResponseEntity.ok(Map.of("status", "read"));
    }

    // PUT /api/notifications/read-all
    @PutMapping("/read-all")
    public ResponseEntity<?> markAllRead() {
        Optional<String> email = currentEmail();
        if (email.isEmpty()) return unauthorized();
        return ResponseEntity.ok(Map.of("updated", notificationService.markAllAsRead(email.get())));
    }

    /**
     * SecurityConfig uses permitAll(), so an unauthenticated request still gets an anonymous
     * token whose principal is the String "anonymousUser" — it must be rejected explicitly.
     */
    private Optional<String> currentEmail() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth instanceof AnonymousAuthenticationToken || !auth.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = auth.getPrincipal();
        if (principal instanceof String email && !email.isBlank()) {
            return Optional.of(email);
        }
        return Optional.empty();
    }

    private ResponseEntity<Map<String, String>> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Map.of("error", "Authentication required. Please log in."));
    }
}
