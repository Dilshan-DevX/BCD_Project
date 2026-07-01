package com.emart.service;

import com.emart.entity.Order;
import com.emart.entity.OrderItem;

import jakarta.annotation.Resource;
import jakarta.ejb.ActivationConfigProperty;
import jakarta.ejb.EJB;
import jakarta.ejb.MessageDriven;
import jakarta.ejb.MessageDrivenContext;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.jms.Message;
import jakarta.jms.MessageListener;
import jakarta.jms.TextMessage;
import jakarta.jms.Topic;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Message-Driven Bean (MDB) for asynchronous order processing.
 *
 * <p><b>Transaction Strategy — Container-Managed Transactions (CMT):</b>
 * MDBs run in a JTA transaction initiated by the container upon message delivery.
 * If this method completes normally, the transaction commits, and the message
 * is acknowledged (removed from the queue). If a system exception occurs or
 * {@code mdc.setRollbackOnly()} is called, the transaction rolls back, and the
 * message is returned to the queue for redelivery.</p>
 *
 * <p><b>Poison Message Handling (DLQ Pattern):</b>
 * To prevent a malformed message from causing an infinite redelivery loop
 * (a "poison message"), the EJB container monitors delivery attempts. If
 * {@code maxSessionTaskFailures} is exceeded, the message is moved to a
 * Dead Letter Queue (DLQ). This MDB also catches business logic errors
 * and gracefully acknowledges the message without rolling back the transaction,
 * logging the failure instead of endlessly retrying.</p>
 *
 * <p><b>Database Strategy — Hybrid JDBC+JPA:</b>
 * Similar to {@code CheckOutService}, this uses raw JDBC for the inventory
 * version-check update (to prevent JPA hydration overhead on high-contention rows)
 * and JPA for persisting the final Order.</p>
 */
@MessageDriven(activationConfig = {
        @ActivationConfigProperty(propertyName = "destinationLookup", propertyValue = "java:global/jms/OrderQueue"),
        @ActivationConfigProperty(propertyName = "destinationType", propertyValue = "jakarta.jms.Queue"),
        @ActivationConfigProperty(propertyName = "acknowledgeMode", propertyValue = "Auto-acknowledge")
})
public class OrderProcessorMDB implements MessageListener {

    private static final Logger LOGGER = Logger.getLogger(OrderProcessorMDB.class.getName());

    @Resource
    private MessageDrivenContext mdc;

    @Resource(lookup = "jdbc/EMartDS")
    private DataSource dataSource;

    @PersistenceContext(unitName = "EMartPU")
    private EntityManager em;

    @EJB
    private AuditService auditService;

    @EJB
    private AsyncNotificationService notificationService;

    @Inject
    private JMSContext jmsContext;

    @Resource(lookup = "java:global/jms/InventoryTopic")
    private Topic inventoryTopic;

    @Override
    public void onMessage(Message message) {
        try {
            if (message instanceof TextMessage) {
                String payload = ((TextMessage) message).getText();
                LOGGER.info("OrderProcessorMDB: Processing async order: " + payload);

                // Payload format: itemId,quantity,email
                String[] orderData = payload.split(",");
                if (orderData.length != 3) {
                    LOGGER.warning("Malformed message payload (skipping): " + payload);
                    return; // Acknowledge without rollback to discard poison message
                }

                int itemId = Integer.parseInt(orderData[0]);
                int quantity = Integer.parseInt(orderData[1]);
                String email = orderData[2];

                int newQuantity = processOrderWithTransaction(itemId, quantity, email);

                if (newQuantity >= 0) {
                    // Send notification
                    notificationService.sendOrderConfirmation(itemId, email); // Assuming itemId is orderId for simplicity here, though Order entity has its own ID
                    
                    // Publish to InventoryTopic for cluster-wide cache invalidation (idempotent absolute quantity)
                    String topicPayload = itemId + ":" + newQuantity;
                    jmsContext.createProducer().send(inventoryTopic, topicPayload);
                    LOGGER.fine("Published inventory invalidation event to topic for Item ID: " + itemId + " | New Qty: " + newQuantity);
                } else {
                    // Business failure (e.g. out of stock after JMS delay).
                    // We DO NOT rollback the transaction because we want to acknowledge 
                    // the message (it shouldn't be redelivered if stock is genuinely out).
                    LOGGER.info("OrderProcessorMDB: Order failed business validation. Discarding message.");
                }
            } else {
                LOGGER.warning("OrderProcessorMDB received non-TextMessage. Discarding.");
            }
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Critical Error inside MDB processing. Rolling back transaction.", e);
            // Roll back the JTA transaction so the message is redelivered or sent to DLQ
            mdc.setRollbackOnly();
        }
    }

    /**
     * Executes the order processing logic. 
     * Uses raw JDBC for inventory check and update, and JPA for order creation.
     * @return the new absolute quantity if successful, or -1 if failed
     */
    private int processOrderWithTransaction(int itemId, int quantity, String email) throws Exception {
        long startTime = System.currentTimeMillis();

        try (Connection connection = dataSource.getConnection()) {
            // Note: The EJB container has already started a JTA transaction. 
            // The connection obtained here will participate in it.
            
            String checkQuery = "SELECT quantity, version, price FROM inventory WHERE item_id = ?";
            int currentQty = 0;
            int currentVersion = 0;
            BigDecimal unitPrice = BigDecimal.ZERO;

            try (PreparedStatement psCheck = connection.prepareStatement(checkQuery)) {
                psCheck.setInt(1, itemId);
                try (ResultSet rs = psCheck.executeQuery()) {
                    if (rs.next()) {
                        currentQty = rs.getInt("quantity");
                        currentVersion = rs.getInt("version");
                        unitPrice = rs.getBigDecimal("price");
                    } else {
                        LOGGER.warning("Item ID " + itemId + " not found!");
                        return -1;
                    }
                }
            }

            if (currentQty < quantity) {
                LOGGER.warning("Insufficient stock for Item ID " + itemId + ". Wanted: " + quantity + ", Available: " + currentQty);
                return -1;
            }

            String updateQuery = "UPDATE inventory SET quantity = quantity - ?, version = version + 1 WHERE item_id = ? AND version = ?";
            try (PreparedStatement psUpdate = connection.prepareStatement(updateQuery)) {
                psUpdate.setInt(1, quantity);
                psUpdate.setInt(2, itemId);
                psUpdate.setInt(3, currentVersion);

                int rowsUpdated = psUpdate.executeUpdate();
                if (rowsUpdated == 0) {
                    LOGGER.warning("Optimistic lock failure for Item ID " + itemId + " in MDB. Will throw exception to trigger redelivery.");
                    throw new RuntimeException("Optimistic lock failure. Retrying message delivery.");
                }
            }

            BigDecimal totalAmount = unitPrice.multiply(BigDecimal.valueOf(quantity));

            // Create Order using JPA
            Order order = new Order(email);
            order.setTotalAmount(totalAmount);
            order.setStatus("COMPLETED"); // Async quick-buy orders are immediately completed
            order.setPaymentMethod("QUICK_BUY");

            OrderItem orderItem = new OrderItem();
            orderItem.setOrder(order);
            orderItem.setProductName("Item #" + itemId); // In reality we'd look up the actual name
            orderItem.setQuantity(quantity);
            orderItem.setUnitPrice(unitPrice);
            
            order.addItem(orderItem);
            
            em.persist(order);
            
            // Log audit asynchronously
            auditService.logAsync("ORDER", null, "CREATE", null, 
                    "{\"email\":\"" + email + "\", \"total\":" + totalAmount + ", \"items\":1}", "SYSTEM_MDB");

            LOGGER.info("OrderProcessorMDB: Successfully processed order for " + email + " in " + (System.currentTimeMillis() - startTime) + "ms");
            return currentQty - quantity;
        }
    }
}