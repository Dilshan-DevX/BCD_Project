package com.emart.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * OrderItem entity representing a line item within an order.
 *
 * <p><b>Price Snapshot Strategy:</b> The {@code unitPrice} is captured at the time
 * of purchase, not referenced from the current product price. This ensures
 * historical order accuracy even if product prices change after the order is placed.
 * This is a standard e-commerce pattern (Amazon, Shopify, etc.).</p>
 *
 * <p><b>Computed Column:</b> {@code subtotal} is a MySQL GENERATED ALWAYS AS column
 * ({@code quantity * unit_price}). In the JPA entity, it's marked as
 * {@code insertable = false, updatable = false} since the database computes it.</p>
 */
@Entity
@Table(name = "order_items",
    indexes = {
        @Index(name = "idx_order_item_order", columnList = "order_id"),
        @Index(name = "idx_order_item_product", columnList = "product_id")
    }
)
@NamedQueries({
    @NamedQuery(
        name = "OrderItem.findByOrderId",
        query = "SELECT oi FROM OrderItem oi WHERE oi.order.orderId = :orderId"
    ),
    @NamedQuery(
        name = "OrderItem.findTopSellingProducts",
        query = "SELECT oi.productName, SUM(oi.quantity) AS totalSold " +
                "FROM OrderItem oi GROUP BY oi.productName ORDER BY totalSold DESC"
    )
})
public class OrderItem implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_item_id")
    private Long orderItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false,
                foreignKey = @ForeignKey(name = "fk_order_item_order"))
    private Order order;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id",
                foreignKey = @ForeignKey(name = "fk_order_item_product"))
    private Product product;

    @Column(name = "product_name", nullable = false, length = 255)
    private String productName;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    /**
     * Snapshot of the product price at the time of purchase.
     */
    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    /**
     * Database-computed column (GENERATED ALWAYS AS quantity * unit_price).
     * Read-only in JPA — the database handles computation.
     */
    @Column(name = "subtotal", insertable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal subtotal;

    // ========================================================================
    // Constructors
    // ========================================================================

    public OrderItem() {
        // Required by JPA specification
    }

    public OrderItem(Order order, Product product, String productName,
                     Integer quantity, BigDecimal unitPrice) {
        this.order = order;
        this.product = product;
        this.productName = productName;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
    }

    // ========================================================================
    // Business Methods
    // ========================================================================

    /**
     * Computes subtotal in application code (used before entity is persisted
     * and the DB-computed column is not yet available).
     */
    public BigDecimal getSubtotal() {
        if (subtotal != null) {
            return subtotal;
        }
        if (unitPrice != null && quantity != null) {
            return unitPrice.multiply(BigDecimal.valueOf(quantity));
        }
        return BigDecimal.ZERO;
    }

    // ========================================================================
    // Equality (based on order + product combination)
    // ========================================================================

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        OrderItem orderItem = (OrderItem) o;
        return orderItemId != null && Objects.equals(orderItemId, orderItem.orderItemId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    @Override
    public String toString() {
        return "OrderItem{id=" + orderItemId + ", product='" + productName +
               "', qty=" + quantity + ", unitPrice=" + unitPrice + "}";
    }

    // ========================================================================
    // Getters and Setters
    // ========================================================================

    public Long getOrderItemId() { return orderItemId; }
    public void setOrderItemId(Long orderItemId) { this.orderItemId = orderItemId; }

    public Order getOrder() { return order; }
    public void setOrder(Order order) { this.order = order; }

    public Product getProduct() { return product; }
    public void setProduct(Product product) { this.product = product; }

    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }

    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }

    public BigDecimal getUnitPrice() { return unitPrice; }
    public void setUnitPrice(BigDecimal unitPrice) { this.unitPrice = unitPrice; }
}
