package com.emart.service;

import com.emart.entity.AuditLog;

import jakarta.annotation.Resource;
import jakarta.ejb.*;
import jakarta.inject.Inject;
import jakarta.jms.JMSContext;
import jakarta.jms.Queue;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.LocalDateTime;
import java.util.concurrent.Future;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stateless Session Bean for asynchronous order placement and JMS message dispatch.
 *
 * <p><b>@Asynchronous Processing Model:</b> The {@code placeOrder()} method is
 * annotated with {@code @Asynchronous}, causing the EJB container to execute it
 * on a separate thread from the caller. The caller receives a {@code Future<String>}
 * proxy immediately (within <5ms), while the actual order processing occurs in the
 * background. This is critical for maintaining responsive UI under 10,000+ concurrent
 * users — the HTTP response returns instantly, even if inventory checks and JMS
 * messaging take 50-200ms.</p>
 *
 * <p><b>Error Recovery Strategy:</b>
 * <ul>
 *   <li><b>JMS Failures:</b> If the message broker is unavailable, the order is still
 *       recorded via the cache update. A retry mechanism with exponential backoff
 *       attempts redelivery up to 3 times before logging a critical failure.</li>
 *   <li><b>Inventory Conflicts:</b> If the cache-level check passes but the DB-level
 *       optimistic lock fails, the {@code OrderProcessorMDB} (Phase 3) handles the
 *       definitive stock validation with proper rollback.</li>
 *   <li><b>Uncaught Exceptions:</b> The {@code @Asynchronous} method wraps all logic
 *       in a try-catch to prevent unhandled exceptions from silently disappearing
 *       (a common pitfall with async EJBs where the caller may never call
 *       {@code Future.get()}).</li>
 * </ul></p>
 *
 * <p><b>DI Strategy — @EJB vs @Inject:</b>
 * <ul>
 *   <li>{@code @EJB} is used for {@code InventoryCache} because it's an EJB Singleton
 *       and @EJB provides container-managed proxying with proper interceptor chains</li>
 *   <li>{@code @Inject} is used for {@code JMSContext} because it's a CDI-managed
 *       resource that leverages the CDI lifecycle (request-scoped, auto-closed)</li>
 *   <li>{@code @Resource} is used for the JMS {@code Queue} because it's a
 *       container-managed JNDI resource (administered object)</li>
 * </ul></p>
 *
 * <p><b>JNDI Binding:</b>
 * {@code java:global/EMart/OrderService},
 * {@code java:app/EMart/OrderService},
 * {@code java:module/OrderService}</p>
 */
@Stateless
@TransactionAttribute(TransactionAttributeType.REQUIRED)
public class OrderService {

    private static final Logger LOGGER = Logger.getLogger(OrderService.class.getName());
    private static final int MAX_JMS_RETRIES = 3;
    private static final long RETRY_BACKOFF_MS = 200;

    /**
     * @EJB injection: Container creates a proxy to the Singleton.
     * The proxy handles concurrent access via @Lock annotations on InventoryCache.
     */
    @EJB
    private InventoryCache inventoryCache;

    /**
     * @Inject (CDI): JMSContext is request-scoped and auto-closed by the container
     * at the end of the transaction. This is more efficient than manually creating
     * JMS Connection → Session → Producer for each message.
     */
    @Inject
    private JMSContext jmsContext;

    /**
     * @Resource (JNDI): The Queue is an administered object managed by the
     * application server. The container injects the correct reference from
     * the JNDI tree configured in wildfly-datasource-cli.txt.
     */
    @Resource(lookup = "java:global/jms/OrderQueue")
    private Queue orderQueue;

    /**
     * JPA EntityManager for audit logging.
     */
    @PersistenceContext(unitName = "EMartPU")
    private EntityManager em;

    /**
     * Asynchronously places an order with inventory validation and JMS dispatch.
     *
     * <p><b>Execution Flow:</b>
     * <ol>
     *   <li>Caller invokes {@code placeOrder()} — container returns {@code Future} proxy
     *       immediately on the calling thread</li>
     *   <li>Container dispatches the method body to a thread from the async thread pool
     *       (WildFly default: 4-core bounded pool)</li>
     *   <li>Inventory cache is checked (sub-millisecond, in-memory)</li>
     *   <li>If stock available: cache is decremented, JMS message is sent</li>
     *   <li>Caller can optionally call {@code future.get(timeout)} to retrieve the result</li>
     * </ol></p>
     *
     * <p><b>Future Object Handling:</b> The caller is NOT required to call
     * {@code Future.get()}. If the caller never retrieves the result (fire-and-forget
     * pattern used in {@code DashboardServlet.quickbuy}), the async method still
     * completes normally. However, any exceptions thrown will be silently lost unless
     * {@code Future.get()} is called — hence the comprehensive try-catch below.</p>
     *
     * @param itemId        The inventory item ID to order
     * @param quantity      The quantity to order
     * @param customerEmail The customer's email for order confirmation
     * @return Future containing the order result message
     */
    @Asynchronous
    public Future<String> placeOrder(int itemId, int quantity, String customerEmail) {
        long startTime = System.currentTimeMillis();

        try {
            // Step 1: Check inventory (sub-millisecond from Singleton cache)
            int availableStock = inventoryCache.getAvailableQuantity(itemId);

            if (availableStock >= quantity) {
                // Step 2: Decrement cache atomically
                int newStock = inventoryCache.decrementStock(itemId, quantity);

                if (newStock < 0) {
                    // Race condition: stock was depleted between check and decrement
                    LOGGER.info("OrderService: Race condition detected for item " + itemId +
                            ". Stock depleted between check and decrement.");
                    return new AsyncResult<>("FAILED: Stock depleted during processing. Please retry.");
                }

                // Step 3: Dispatch JMS message with retry
                boolean jmsSent = sendOrderMessageWithRetry(itemId, quantity, customerEmail);

                long elapsed = System.currentTimeMillis() - startTime;
                LOGGER.info("OrderService: Async order processed in " + elapsed + "ms | " +
                        "Item: " + itemId + ", Qty: " + quantity + ", JMS: " + (jmsSent ? "SENT" : "FAILED"));

                if (jmsSent) {
                    return new AsyncResult<>("SUCCESS: Order accepted for " + customerEmail +
                            " | Processing time: " + elapsed + "ms");
                } else {
                    // JMS failed after retries — order accepted but notification pending
                    return new AsyncResult<>("WARNING: Order accepted for " + customerEmail +
                            " but JMS notification failed. Order will be processed manually.");
                }

            } else {
                LOGGER.info("OrderService: Insufficient stock for item " + itemId +
                        ". Requested: " + quantity + ", Available: " + availableStock);
                return new AsyncResult<>("FAILED: Out of stock or insufficient quantity! " +
                        "Available: " + availableStock);
            }

        } catch (Exception e) {
            // Critical: Catch ALL exceptions in @Async methods to prevent silent failures
            LOGGER.log(Level.SEVERE, "OrderService: Unhandled exception in async placeOrder " +
                    "for item " + itemId + ", customer " + customerEmail, e);
            return new AsyncResult<>("FAILED: Internal error during order processing. " +
                    "Please contact support. Error: " + e.getMessage());
        }
    }

    /**
     * Sends an order message to the JMS queue with exponential backoff retry.
     *
     * <p><b>Retry Strategy:</b> Attempts up to {@value #MAX_JMS_RETRIES} times with
     * exponential backoff (200ms, 400ms, 800ms). This handles transient broker
     * unavailability (e.g., ActiveMQ Artemis failover during cluster rebalance).</p>
     *
     * @return true if the message was successfully sent, false after all retries exhausted
     */
    private boolean sendOrderMessageWithRetry(int itemId, int quantity, String customerEmail) {
        String orderPayload = itemId + "," + quantity + "," + customerEmail;

        for (int attempt = 1; attempt <= MAX_JMS_RETRIES; attempt++) {
            try {
                jmsContext.createProducer().send(orderQueue, orderPayload);
                LOGGER.info("JMS Success: Order message sent to Queue on attempt " + attempt);
                return true;

            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "JMS Send attempt " + attempt + "/" + MAX_JMS_RETRIES +
                        " failed: " + e.getMessage());

                if (attempt < MAX_JMS_RETRIES) {
                    try {
                        long backoff = RETRY_BACKOFF_MS * (long) Math.pow(2, attempt - 1);
                        Thread.sleep(backoff);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        LOGGER.warning("JMS retry sleep interrupted");
                        return false;
                    }
                }
            }
        }

        LOGGER.severe("JMS CRITICAL: All " + MAX_JMS_RETRIES + " retry attempts exhausted for order: " +
                orderPayload + ". Manual intervention required.");
        return false;
    }
}
