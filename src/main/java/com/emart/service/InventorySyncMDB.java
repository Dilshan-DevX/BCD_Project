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
 * Message-Driven Bean (MDB) for cluster-wide inventory cache synchronization.
 *
 * <p><b>Pub/Sub Architecture:</b>
 * This MDB consumes messages from the {@code InventoryTopic} (a JMS Topic, not a Queue).
 * In a clustered WildFly environment, every node runs an instance of this MDB.
 * When a successful checkout occurs on Node A, it publishes a message to the Topic.
 * The broker broadcasts this message to all nodes (A, B, C), and their respective
 * {@code InventorySyncMDB}s update their local {@code InventoryCache} Singletons.</p>
 *
 * <p><b>Idempotent Cache Invalidation:</b>
 * The payload is {@code itemId:absoluteNewQuantity} (e.g., "42:15").
 * Using the absolute new quantity instead of the decremented amount (-5) makes
 * the cache update idempotent. If Node A receives its own message, or if a message
 * is delivered twice, setting the cache to '15' repeatedly is safe and doesn't
 * corrupt the inventory state.</p>
 */
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(propertyName = "destinationLookup", propertyValue = "java:global/jms/InventoryTopic"),
        @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Topic"),
        @ActivationConfigProperty(propertyName = "acknowledgeMode", propertyValue = "Auto-acknowledge")
})
public class InventorySyncMDB implements MessageListener {

    private static final Logger LOGGER = Logger.getLogger(InventorySyncMDB.class.getName());

    @EJB
    private InventoryCache inventoryCache;

    @Override
    public void onMessage(Message message) {
        try {
            if (message instanceof TextMessage) {
                String payload = ((TextMessage) message).getText();
                LOGGER.fine("InventorySyncMDB received cache invalidation event: " + payload);

                // Payload format: itemId:newAbsoluteQuantity
                String[] parts = payload.split(":");
                if (parts.length != 2) {
                    LOGGER.warning("Malformed inventory sync payload: " + payload);
                    return;
                }

                int itemId = Integer.parseInt(parts[0]);
                int newQuantity = Integer.parseInt(parts[1]);

                // Update the local node's Singleton cache
                inventoryCache.updateMemoryOnly(itemId, newQuantity);
                
                LOGGER.info("Cluster Sync: Updated local cache for Item ID " + itemId + " to " + newQuantity);
            }
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Failed to process inventory sync message", e);
        }
    }
}
