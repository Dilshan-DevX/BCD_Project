package com.emart.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Order entity representing a customer purchase transaction.
 *
 * <p><b>Status Lifecycle:</b>
 * {@code PENDING → PROCESSING → PROCESSED → COMPLETED}
 * with optional transitions to {@code CANCELLED} or {@code REFUNDED}.
 * The MDB ({@code OrderProcessorMDB}) drives the PENDING → PROCESSED transition
 * asynchronously via JMS.</p>
 *
 * <p><b>Index Strategy:</b> Composite index on {@code (customer_id, created_at DESC)}
 * optimizes the "My Orders" query pattern where customers view recent orders first.
 * Separate index on {@code status} supports admin dashboard filtering.</p>
 *
 * <p><b>Customer Relationship:</b> Uses {@code SET NULL} on delete so order history
 * is preserved even if a customer account is removed (regulatory compliance).</p>
 */
@Entity
@Table(name = "orders",
    indexes = {
        @Index(name = "idx_order_customer_date", columnList = "customer_id, created_at DESC"),
        @Index(name = "idx_order_status", columnList = "status"),
        @Index(name = "idx_order_created", columnList = "created_at")
    }
)
@NamedQueries({
    @NamedQuery(
        name = "Order.findByCustomerEmail",
        query = "SELECT o FROM Order o WHERE o.customerEmail = :email ORDER BY o.createdAt DESC"
    ),
    @NamedQuery(
        name = "Order.findByStatus",
        query = "SELECT o FROM Order o WHERE o.status = :status ORDER BY o.createdAt DESC"
    ),
    @NamedQuery(
        name = "Order.findRecentOrders",
        query = "SELECT o FROM Order o ORDER BY o.createdAt DESC"
    ),
    @NamedQuery(
        name = "Order.countByStatus",
        query = "SELECT o.status, COUNT(o) FROM Order o GROUP BY o.status"
    )
})
public class Order implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_id")
    private Long orderId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", foreignKey = @ForeignKey(name = "fk_order_customer"))
    private Customer customer;

    @Column(name = "customer_email", nullable = false, length = 255)
    private String customerEmail;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "PENDING";

    @Column(name = "payment_method", length = 50)
    private String paymentMethod;

    @Column(name = "shipping_address", columnDefinition = "TEXT")
    private String shippingAddress;

    @Column(name = "notes", columnDefinition = "TEXT")
    private String notes;

    /**
     * Order line items. CascadeType.ALL ensures items are persisted/removed
     * with their parent order. orphanRemoval ensures removed items are deleted.
     */
    @OneToMany(mappedBy = "order", fetch = FetchType.LAZY,
               cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Version
    @Column(name = "version")
    private Integer version;

    // ========================================================================
    // Lifecycle Callbacks
    // ========================================================================

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    // ========================================================================
    // Business Methods
    // ========================================================================

    /**
     * Adds an item to this order and maintains the bidirectional relationship.
     */
    public void addItem(OrderItem item) {
        items.add(item);
        item.setOrder(this);
    }

    /**
     * Removes an item from this order and clears the bidirectional relationship.
     */
    public void removeItem(OrderItem item) {
        items.remove(item);
        item.setOrder(null);
    }

    /**
     * Recalculates the total amount from all line items.
     */
    public void recalculateTotal() {
        this.totalAmount = items.stream()
                .map(OrderItem::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ========================================================================
    // Constructors
    // ========================================================================

    public Order() {
        // Required by JPA specification
    }

    public Order(String customerEmail) {
        this.customerEmail = customerEmail;
    }

    public Order(Customer customer, String customerEmail) {
        this.customer = customer;
        this.customerEmail = customerEmail;
    }

    // ========================================================================
    // Equality based on orderId (surrogate key — orders have no natural key)
    // ========================================================================

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Order order = (Order) o;
        return orderId != null && Objects.equals(orderId, order.orderId);
    }

    @Override
    public int hashCode() {
        // Consistent hashCode for JPA entities with generated IDs
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "Order{id=" + orderId + ", email='" + customerEmail +
               "', total=" + totalAmount + ", status='" + status + "'}";
    }

    // ========================================================================
    // Getters and Setters
    // ========================================================================

    public Long getOrderId() { return orderId; }
    public void setOrderId(Long orderId) { this.orderId = orderId; }

    public Customer getCustomer() { return customer; }
    public void setCustomer(Customer customer) { this.customer = customer; }

    public String getCustomerEmail() { return customerEmail; }
    public void setCustomerEmail(String customerEmail) { this.customerEmail = customerEmail; }

    public BigDecimal getTotalAmount() { return totalAmount; }
    public void setTotalAmount(BigDecimal totalAmount) { this.totalAmount = totalAmount; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }

    public String getShippingAddress() { return shippingAddress; }
    public void setShippingAddress(String shippingAddress) { this.shippingAddress = shippingAddress; }

    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }

    public List<OrderItem> getItems() { return items; }
    public void setItems(List<OrderItem> items) { this.items = items; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public Integer getVersion() { return version; }
}
