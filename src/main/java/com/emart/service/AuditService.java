package com.emart.service;

import com.emart.entity.AuditLog;

import jakarta.ejb.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stateless Session Bean providing centralized audit logging.
 *
 * <p><b>Transaction Strategy — REQUIRES_NEW:</b> Audit log entries are persisted
 * in a SEPARATE transaction from the calling business method. This ensures that:
 * <ul>
 *   <li>If the business transaction rolls back (e.g., insufficient stock), the audit
 *       entry recording the ATTEMPT is still committed — critical for security auditing</li>
 *   <li>If the audit insert fails (e.g., disk full), the business transaction is NOT
 *       affected — the order still completes</li>
 * </ul>
 * This is the standard pattern for audit logging in enterprise systems (similar to
 * how database trigger-based auditing operates independently of the triggering DML).</p>
 *
 * <p><b>@Asynchronous Audit:</b> The {@code logAsync()} method performs audit logging
 * on a background thread to eliminate audit I/O overhead from the critical path.
 * For a checkout with 5 items, synchronous audit logging adds ~25ms (5 DB inserts).
 * Async audit reduces this to ~0ms on the calling thread.</p>
 *
 * <p><b>JNDI Binding:</b>
 * {@code java:global/EMart/AuditService},
 * {@code java:app/EMart/AuditService},
 * {@code java:module/AuditService}</p>
 */
@Stateless
public class AuditService {

    private static final Logger LOGGER = Logger.getLogger(AuditService.class.getName());

    @PersistenceContext(unitName = "EMartPU")
    private EntityManager em;

    /**
     * Synchronously logs an audit entry within its own transaction.
     *
     * @param entityType  The entity type being audited (e.g., "ORDER", "INVENTORY")
     * @param entityId    The ID of the entity being audited
     * @param action      The action performed ("CREATE", "UPDATE", "DELETE", "STATUS_CHANGE")
     * @param oldValue    JSON representation of the previous state (null for CREATE)
     * @param newValue    JSON representation of the new state
     * @param performedBy The user or system component performing the action
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void log(String entityType, Long entityId, String action,
                    String oldValue, String newValue, String performedBy) {
        try {
            AuditLog entry = new AuditLog(entityType, entityId, action,
                    oldValue, newValue, performedBy);
            em.persist(entry);
            LOGGER.fine("Audit logged: " + entityType + "#" + entityId +
                    " [" + action + "] by " + performedBy);
        } catch (Exception e) {
            // Never let audit failures propagate to business logic
            LOGGER.log(Level.SEVERE, "Audit logging failed for " + entityType +
                    "#" + entityId + ": " + e.getMessage(), e);
        }
    }

    /**
     * Asynchronously logs an audit entry on a background thread.
     *
     * <p><b>Fire-and-Forget:</b> The calling code does not wait for the audit
     * to complete. The container dispatches this to the async thread pool.
     * Any exceptions are caught and logged internally — they never propagate
     * to the caller (which would require calling {@code Future.get()}).</p>
     *
     * <p><b>Use Case:</b> Non-critical audit events (search queries, cache refreshes)
     * where the ~5ms per audit insert should not impact response latency.</p>
     *
     * @param entityType  The entity type being audited
     * @param entityId    The ID of the entity being audited
     * @param action      The action performed
     * @param oldValue    Previous state (JSON)
     * @param newValue    New state (JSON)
     * @param performedBy Who performed the action
     */
    @Asynchronous
    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void logAsync(String entityType, Long entityId, String action,
                         String oldValue, String newValue, String performedBy) {
        try {
            AuditLog entry = new AuditLog(entityType, entityId, action,
                    oldValue, newValue, performedBy);
            em.persist(entry);
            LOGGER.fine("Async audit logged: " + entityType + "#" + entityId +
                    " [" + action + "] by " + performedBy);
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "Async audit logging failed for " + entityType +
                    "#" + entityId + ": " + e.getMessage(), e);
        }
    }

    /**
     * Convenience method: logs an entity creation event.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void logCreate(String entityType, Long entityId, String newValue, String performedBy) {
        log(entityType, entityId, "CREATE", null, newValue, performedBy);
    }

    /**
     * Convenience method: logs a status change event.
     */
    @TransactionAttribute(TransactionAttributeType.REQUIRES_NEW)
    public void logStatusChange(String entityType, Long entityId,
                                 String oldStatus, String newStatus, String performedBy) {
        log(entityType, entityId, "STATUS_CHANGE",
                "{\"status\":\"" + oldStatus + "\"}",
                "{\"status\":\"" + newStatus + "\"}", performedBy);
    }
}
