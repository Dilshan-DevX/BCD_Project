package com.emart.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * AuditLog entity providing an immutable audit trail for compliance and debugging.
 *
 * <p><b>Design Principle — Immutability:</b> This entity is INSERT-ONLY in the
 * application layer. No UPDATE or DELETE operations should ever target audit records.
 * The absence of {@code @PreUpdate} callbacks and the lack of setter methods for
 * {@code auditId} and {@code performedAt} enforce this at the entity level.</p>
 *
 * <p><b>JSON Columns:</b> {@code oldValue} and {@code newValue} store the previous
 * and current state as JSON strings, leveraging MySQL 8.0's native JSON type for
 * queryable audit data (e.g., {@code JSON_EXTRACT(old_value, '$.status')}).</p>
 *
 * <p><b>NFR — Compliance:</b> Financial regulations (PCI-DSS for payment data,
 * SOX for audit trails) require immutable records of state changes. This entity
 * satisfies that requirement at the application layer.</p>
 */
@Entity
@Table(name = "audit_log",
    indexes = {
        @Index(name = "idx_audit_entity", columnList = "entity_type, entity_id"),
        @Index(name = "idx_audit_time", columnList = "performed_at"),
        @Index(name = "idx_audit_user", columnList = "performed_by")
    }
)
@NamedQueries({
    @NamedQuery(
        name = "AuditLog.findByEntity",
        query = "SELECT a FROM AuditLog a WHERE a.entityType = :entityType AND a.entityId = :entityId ORDER BY a.performedAt DESC"
    ),
    @NamedQuery(
        name = "AuditLog.findByPerformer",
        query = "SELECT a FROM AuditLog a WHERE a.performedBy = :performer ORDER BY a.performedAt DESC"
    ),
    @NamedQuery(
        name = "AuditLog.findByDateRange",
        query = "SELECT a FROM AuditLog a WHERE a.performedAt BETWEEN :startDate AND :endDate ORDER BY a.performedAt DESC"
    )
})
public class AuditLog implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "audit_id")
    private Long auditId;

    @Column(name = "entity_type", nullable = false, length = 50)
    private String entityType;

    @Column(name = "entity_id", nullable = false)
    private Long entityId;

    @Column(name = "action", nullable = false, length = 20)
    private String action;

    @Column(name = "old_value", columnDefinition = "JSON")
    private String oldValue;

    @Column(name = "new_value", columnDefinition = "JSON")
    private String newValue;

    @Column(name = "performed_by", length = 255)
    private String performedBy = "SYSTEM";

    @Column(name = "performed_at", nullable = false, updatable = false)
    private LocalDateTime performedAt;

    // ========================================================================
    // Lifecycle Callbacks
    // ========================================================================

    @PrePersist
    protected void onCreate() {
        this.performedAt = LocalDateTime.now();
    }

    // ========================================================================
    // Constructors
    // ========================================================================

    public AuditLog() {
        // Required by JPA specification
    }

    public AuditLog(String entityType, Long entityId, String action,
                    String oldValue, String newValue, String performedBy) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.action = action;
        this.oldValue = oldValue;
        this.newValue = newValue;
        this.performedBy = performedBy;
    }

    // ========================================================================
    // Factory Methods (convenience for common audit patterns)
    // ========================================================================

    public static AuditLog createEntry(String entityType, Long entityId,
                                        String newValue, String performedBy) {
        return new AuditLog(entityType, entityId, "CREATE", null, newValue, performedBy);
    }

    public static AuditLog updateEntry(String entityType, Long entityId,
                                        String oldValue, String newValue, String performedBy) {
        return new AuditLog(entityType, entityId, "UPDATE", oldValue, newValue, performedBy);
    }

    public static AuditLog statusChangeEntry(String entityType, Long entityId,
                                              String oldStatus, String newStatus, String performedBy) {
        return new AuditLog(entityType, entityId, "STATUS_CHANGE",
                "{\"status\":\"" + oldStatus + "\"}", "{\"status\":\"" + newStatus + "\"}", performedBy);
    }

    // ========================================================================
    // Equality
    // ========================================================================

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        AuditLog auditLog = (AuditLog) o;
        return auditId != null && Objects.equals(auditId, auditLog.auditId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "AuditLog{id=" + auditId + ", entity=" + entityType + "#" + entityId +
               ", action='" + action + "', by='" + performedBy +
               "', at=" + performedAt + "}";
    }

    // ========================================================================
    // Getters (no setters for auditId and performedAt — immutable)
    // ========================================================================

    public Long getAuditId() { return auditId; }

    public String getEntityType() { return entityType; }
    public void setEntityType(String entityType) { this.entityType = entityType; }

    public Long getEntityId() { return entityId; }
    public void setEntityId(Long entityId) { this.entityId = entityId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getOldValue() { return oldValue; }
    public void setOldValue(String oldValue) { this.oldValue = oldValue; }

    public String getNewValue() { return newValue; }
    public void setNewValue(String newValue) { this.newValue = newValue; }

    public String getPerformedBy() { return performedBy; }
    public void setPerformedBy(String performedBy) { this.performedBy = performedBy; }

    public LocalDateTime getPerformedAt() { return performedAt; }
}
