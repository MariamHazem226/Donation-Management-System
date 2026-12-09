package com.givinghands.givinghands.pattern.observer;

import com.givinghands.givinghands.notification.NotificationEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** MR-17: failure isolation, write-after-commit and the single welcome notification (P-02). */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InAppNotificationListenerTest {

    @Mock EmailNotificationListener router;

    private InAppNotificationListener listener;
    private final Map<String, Object> payload = Map.of(NotificationEvents.DONATION_ID, 7L);

    @BeforeEach
    void setUp() {
        listener = new InAppNotificationListener(router);
    }

    @AfterEach
    void cleanUp() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void withoutTransaction_routesImmediately() {
        listener.update(NotificationEvents.USER_DONATION_SUBMITTED, payload);
        verify(router).update(eq(NotificationEvents.USER_DONATION_SUBMITTED), any());
    }

    @Test
    void failingRouter_doesNotBreakThePublisher() {
        doThrow(new RuntimeException("boom")).when(router).update(anyString(), any());
        assertDoesNotThrow(() -> listener.update(NotificationEvents.USER_DONATION_SUBMITTED, payload));
    }

    @Test
    void orgWelcomeApproved_isNotDelivered_soOrganizationGetsOneWelcome() {
        listener.update(NotificationEvents.ORG_WELCOME_APPROVED, Map.of(NotificationEvents.ORGANIZATION_ID, 3L));
        verify(router, never()).update(anyString(), any());

        listener.update(NotificationEvents.ORG_REGISTRATION_WELCOME, Map.of(NotificationEvents.ORGANIZATION_ID, 3L));
        verify(router).update(eq(NotificationEvents.ORG_REGISTRATION_WELCOME), any());
    }

    @Test
    void insideTransaction_waitsForCommit_andNeverRunsOnRollback() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        listener.update(NotificationEvents.USER_DONATION_SUBMITTED, payload);
        verify(router, never()).update(anyString(), any());   // nothing before commit (also true after a rollback)

        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        verify(router).update(eq(NotificationEvents.USER_DONATION_SUBMITTED), any());
    }

    @Test
    void blankEventType_isIgnored() {
        listener.update(" ", payload);
        listener.update(null, payload);
        verify(router, never()).update(anyString(), any());
    }
}
