package com.emart.service;

import jakarta.annotation.Resource;
import jakarta.ejb.*;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.jms.Queue;

import java.time.LocalDateTime;
import java.util.concurrent.Future;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stateless Session Bean providing asynchronous notification dispatch.
 *
 * <p><b>@Asynchronous Pattern — Fire-and-Forget with Error Recovery:</b> All public
 * methods in this bean are {@code @Asynchronous}, meaning the EJB container executes
 * them on a background thread. The caller receives a {@code Future<String>} proxy
 * immediately and can either:
 * <ul>
 *   <li><b>Fire-and-Forget:</b> Ignore the Future — the notification still sends</li>
 *   <li><b>Check Later:</b> Call {@code future.get(timeout, TimeUnit)} to verify delivery</li>
 *   <li><b>Poll Status:</b> Call {@code future.isDone()} to check completion without blocking</li>
 * </ul></p>
 *
 * <p><b>Error Recovery — Comprehensive Strategy:</b>
 * <ol>
 *   <li><b>Try-Catch Wrapper:</b> Every @Async method wraps its entire body in try-catch.
 *       Without this, exceptions in async methods are silently lost if the caller
 *       never calls {@code Future.get()}</li>
 *   <li><b>Retry with Backoff:</b> Transient failures (network blip, broker restart)
 *       are retried with exponential backoff before being logged as permanent failures</li>
 *   <li><b>Graceful Degradation:</b> If notification dispatch fails after retries,
 *       the order is NOT rolled back — the notification is logged for manual retry</li>
 * </ol></p>
 *
 * <p><b>Future Object Handling — Best Practices:</b>
 * <pre>{@code
 * // Pattern 1: Fire-and-forget (dashboard quick actions)
 * asyncNotificationService.sendOrderConfirmation(orderId, email);
 *
 * // Pattern 2: Check result with timeout (checkout flow)
 * Future<String> result = asyncNotificationService.sendOrderConfirmation(orderId, email);
 * try {
 *     String status = result.get(5, TimeUnit.SECONDS);
 *     // Handle success
 * } catch (TimeoutException e) {
 *     // Notification still processing — proceed with checkout
 * } catch (ExecutionException e) {
 *     // Notification failed — log but don't fail checkout
 * }
 *
 * // Pattern 3: Non-blocking check (polling)
 * Future<String> result = asyncNotificationService.sendOrderConfirmation(orderId, email);
 * // ... do other work ...
 * if (result.isDone()) {
 *     String status = result.get(); // Won't block since isDone() returned true
 * }
 * }</pre></p>
 *
 * <p><b>JNDI Binding:</b>
 * {@code java:global/EMart/AsyncNotificationService}</p>
 */
@Stateless
public class AsyncNotificationService {

    private static final Logger LOGGER = Logger.getLogger(AsyncNotificationService.class.getName());
    private static final int MAX_RETRIES = 3;
    private static final long BASE_BACKOFF_MS = 100;

    @EJB
    private AppConfigBean appConfig;

    @Inject
    private JMSContext jmsContext;

    @Resource(lookup = "java:global/jms/NotificationQueue")
    private Queue notificationQueue;

    /**
     * Sends an order confirmation notification asynchronously.
     *
     * <p>In a production system, this would dispatch an email via SMTP or a
     * third-party service (SendGrid, SES). For the prototype, it sends a JMS
     * message to the NotificationQueue for processing by a dedicated MDB.</p>
     *
     * @param orderId       The order ID to confirm
     * @param customerEmail The customer's email address
     * @return Future containing the delivery status
     */
    @Asynchronous
    public Future<String> sendOrderConfirmation(long orderId, String customerEmail) {
        long startTime = System.currentTimeMillis();

        try {
            // Check feature flag before processing
            if (!appConfig.getConfigBoolean("feature.jms.notifications.enabled", true)) {
                LOGGER.info("AsyncNotificationService: JMS notifications disabled by feature flag.");
                return new AsyncResult<>("SKIPPED: Notifications disabled");
            }

            String notificationPayload = String.format(
                    "ORDER_CONFIRM|%d|%s|%s",
                    orderId, customerEmail, LocalDateTime.now().toString()
            );

            boolean sent = sendWithRetry(notificationPayload);
            long elapsed = System.currentTimeMillis() - startTime;

            if (sent) {
                appConfig.incrementMetric("total.notifications.sent");
                LOGGER.info("AsyncNotificationService: Order confirmation sent for Order#" + orderId +
                        " to " + customerEmail + " in " + elapsed + "ms");
                return new AsyncResult<>("SUCCESS: Confirmation sent to " + customerEmail +
                        " in " + elapsed + "ms");
            } else {
                LOGGER.severe("AsyncNotificationService: Failed to send confirmation for Order#" +
                        orderId + " after " + MAX_RETRIES + " retries");
                return new AsyncResult<>("FAILED: Notification delivery failed after " +
                        MAX_RETRIES + " retries");
            }

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "AsyncNotificationService: Unhandled exception sending " +
                    "notification for Order#" + orderId, e);
            return new AsyncResult<>("ERROR: " + e.getMessage());
        }
    }

    /**
     * Sends a low-stock alert notification asynchronously.
     *
     * @param itemId        The inventory item that is low on stock
     * @param currentStock  The current stock level
     * @param reorderLevel  The configured reorder threshold
     * @return Future containing the alert status
     */
    @Asynchronous
    public Future<String> sendLowStockAlert(int itemId, int currentStock, int reorderLevel) {
        try {
            if (!appConfig.getConfigBoolean("feature.inventory.alerts.enabled", true)) {
                return new AsyncResult<>("SKIPPED: Inventory alerts disabled");
            }

            String alertPayload = String.format(
                    "LOW_STOCK_ALERT|%d|%d|%d|%s",
                    itemId, currentStock, reorderLevel, LocalDateTime.now().toString()
            );

            boolean sent = sendWithRetry(alertPayload);

            if (sent) {
                LOGGER.info("AsyncNotificationService: Low stock alert sent for Item#" + itemId +
                        " (stock: " + currentStock + ", threshold: " + reorderLevel + ")");
                return new AsyncResult<>("SUCCESS: Low stock alert sent for Item#" + itemId);
            } else {
                return new AsyncResult<>("FAILED: Low stock alert delivery failed");
            }

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "AsyncNotificationService: Error sending low stock alert " +
                    "for Item#" + itemId, e);
            return new AsyncResult<>("ERROR: " + e.getMessage());
        }
    }

    /**
     * Sends a system health notification (e.g., cache refresh failure, DB connection issue).
     *
     * @param component The system component reporting the issue
     * @param message   The health status message
     * @return Future containing the notification status
     */
    @Asynchronous
    public Future<String> sendSystemHealthAlert(String component, String message) {
        try {
            String healthPayload = String.format(
                    "SYSTEM_HEALTH|%s|%s|%s",
                    component, message, LocalDateTime.now().toString()
            );

            boolean sent = sendWithRetry(healthPayload);
            return new AsyncResult<>(sent ? "SUCCESS: Health alert sent" : "FAILED: Delivery failed");

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "AsyncNotificationService: Error sending health alert " +
                    "for " + component, e);
            return new AsyncResult<>("ERROR: " + e.getMessage());
        }
    }

    // ========================================================================
    // Internal — Retry with Exponential Backoff
    // ========================================================================

    /**
     * Sends a JMS message with exponential backoff retry.
     *
     * <p><b>Backoff Schedule:</b> 100ms → 200ms → 400ms (total max wait: 700ms).
     * This handles transient broker unavailability during ActiveMQ Artemis
     * failover or network micro-partitions.</p>
     *
     * @param payload The message payload to send
     * @return true if sent successfully, false after all retries exhausted
     */
    private boolean sendWithRetry(String payload) {
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                jmsContext.createProducer().send(notificationQueue, payload);
                return true;
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "Notification send attempt " + attempt + "/" +
                        MAX_RETRIES + " failed: " + e.getMessage());

                if (attempt < MAX_RETRIES) {
                    try {
                        long backoff = BASE_BACKOFF_MS * (long) Math.pow(2, attempt - 1);
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
        }
        return false;
    }
}
