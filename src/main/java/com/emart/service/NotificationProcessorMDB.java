package com.emart.service;

import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.EJB;
import jakarta.ejb.MessageDriven;
import jakarta.jms.Message;
import jakarta.jms.MessageListener;
import jakarta.jms.TextMessage;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Message-Driven Bean (MDB) for processing asynchronous notifications.
 *
 * <p><b>Decoupled Notification Architecture:</b>
 * This MDB consumes messages from the {@code NotificationQueue}. The sender
 * (e.g., {@code AsyncNotificationService}) publishes a message and returns
 * immediately, decoupling the main business transaction from the slow process
 * of sending emails or SMS messages.</p>
 *
 * <p><b>Message Formats:</b>
 * The payload is pipe-separated (|) and structured as follows:
 * <ul>
 *   <li>{@code ORDER_CONFIRM|orderId|email|timestamp}</li>
 *   <li>{@code LOW_STOCK_ALERT|itemId|currentStock|reorderLevel|timestamp}</li>
 *   <li>{@code SYSTEM_HEALTH|component|message|timestamp}</li>
 * </ul></p>
 */
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(propertyName = "destinationLookup", propertyValue = "java:global/jms/NotificationQueue"),
        @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Queue"),
        @ActivationConfigProperty(propertyName = "acknowledgeMode", propertyValue = "Auto-acknowledge")
})
public class NotificationProcessorMDB implements MessageListener {

    private static final Logger LOGGER = Logger.getLogger(NotificationProcessorMDB.class.getName());

    @EJB
    private AuditService auditService;

    @Override
    public void onMessage(Message message) {
        try {
            if (message instanceof TextMessage) {
                String payload = ((TextMessage) message).getText();
                LOGGER.info("NotificationProcessorMDB received: " + payload);

                String[] parts = payload.split("\\|");
                if (parts.length < 3) {
                    LOGGER.warning("Malformed notification message discarded: " + payload);
                    return;
                }

                String type = parts[0];
                long startTime = System.currentTimeMillis();

                switch (type) {
                    case "ORDER_CONFIRM":
                        processOrderConfirmation(parts);
                        break;
                    case "LOW_STOCK_ALERT":
                        processLowStockAlert(parts);
                        break;
                    case "SYSTEM_HEALTH":
                        processSystemHealth(parts);
                        break;
                    default:
                        LOGGER.warning("Unknown notification type: " + type);
                }

                long elapsed = System.currentTimeMillis() - startTime;
                LOGGER.info("Notification processed in " + elapsed + "ms");

            } else {
                LOGGER.warning("Received non-TextMessage in NotificationQueue. Discarding.");
            }
        } catch (Exception e) {
            // Log and discard (auto-ack) to prevent DLQ bloat for non-critical notifications
            LOGGER.log(Level.SEVERE, "Error processing notification message", e);
        }
    }

    private void processOrderConfirmation(String[] parts) {
        String orderId = parts[1];
        String email = parts[2];
        
        // Simulate email sending latency (e.g., calling SMTP server or SendGrid API)
        simulateLatency(150);

        LOGGER.info("--> [EMAIL SENT] Order #" + orderId + " confirmation delivered to " + email);
        
        // Audit log the successful dispatch
        auditService.logAsync("NOTIFICATION", Long.parseLong(orderId), "EMAIL_SENT", 
                null, "{\"email\":\"" + email + "\", \"type\":\"ORDER_CONFIRM\"}", "SYSTEM_MDB");
    }

    private void processLowStockAlert(String[] parts) {
        String itemId = parts[1];
        String currentStock = parts[2];
        String reorderLevel = parts[3];

        // Simulate internal SMS or Slack integration latency
        simulateLatency(50);

        LOGGER.warning("--> [ALERT DISPATCHED] Low stock for Item #" + itemId + 
                ". Current: " + currentStock + " (Threshold: " + reorderLevel + ")");
                
        auditService.logAsync("NOTIFICATION", Long.parseLong(itemId), "ALERT_SENT", 
                null, "{\"stock\":\"" + currentStock + "\", \"type\":\"LOW_STOCK_ALERT\"}", "SYSTEM_MDB");
    }

    private void processSystemHealth(String[] parts) {
        String component = parts[1];
        String message = parts[2];

        // Simulate monitoring system ingestion latency
        simulateLatency(20);

        LOGGER.severe("--> [HEALTH INCIDENT] Component: " + component + " - " + message);
    }

    private void simulateLatency(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
