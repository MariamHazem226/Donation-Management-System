package com.givinghands.givinghands.pattern.observer;

import com.givinghands.givinghands.notification.NotificationEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Observer for the in-platform channel (MR-17). It is registered instead of
 * {@link EmailNotificationListener}. Event -> recipient routing is still done by the
 * {@code EmailNotificationListener} routing code, whose four notification services now store
 * in-app notifications instead of sending email. This class adds:
 * <ul>
 *   <li>failure isolation: an exception here never reaches the donation / registration /
 *       approval that published the event;</li>
 *   <li>write-after-commit: when the publisher runs inside a transaction, the rows are written
 *       only after that transaction committed (and not at all if it rolled back);</li>
 *   <li>P-02: ORG_WELCOME_APPROVED is not delivered, because it is published together with
 *       ORG_REGISTRATION_WELCOME, so an organization gets one welcome notification.</li>
 * </ul>
 */
@Component
public class InAppNotificationListener implements NotificationListener {

    private static final Logger log = LoggerFactory.getLogger(InAppNotificationListener.class);

    private final EmailNotificationListener router;

    public InAppNotificationListener(EmailNotificationListener router) {
        this.router = router;
    }

    @Override
    public void update(String eventType, Object data) {
        if (eventType == null || eventType.isBlank()) {
            return;
        }
        if (NotificationEvents.ORG_WELCOME_APPROVED.equals(eventType)) {
            log.debug("In-app listener skipping duplicate welcome event {}", eventType);
            return;
        }

        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    route(eventType, data);
                }
            });
        } else {
            route(eventType, data);
        }
    }

    private void route(String eventType, Object data) {
        try {
            router.update(eventType, data);
        } catch (Exception e) {
            log.error("In-app notification failed for eventType={} (main action is not affected)", eventType, e);
        }
    }
}
