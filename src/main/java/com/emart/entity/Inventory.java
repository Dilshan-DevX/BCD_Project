package com.emart.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Inventory entity tracking stock levels for EMart products.
 *
 * <p><b>Critical Design Decision — Separation from Products:</b> Inventory is
 * deliberately modeled as a separate table from {@link Product}. Under 10,000+
 * concurrent users, inventory updates (stock decrements during checkout) are the
 * highest-contention write path. By isolating inventory into its own table:
 * <ul>
 *   <li>Product catalog reads (browsing) don't contend with inventory writes</li>
 *   <li>InnoDB row-level locks on inventory rows don't block product metadata reads</li>
 *   <li>The Singleton {@code InventoryCache} can be refreshed independently</li>
 * </ul>
 *
 * <p><b>Optimistic Locking:</b> The {@code @Version} column prevents lost updates
 * when multiple threads decrement the same inventory row simultaneously. The
 * existing {@code CheckOutService} already implements version-check UPDATE queries;
 * this entity formalizes that pattern at the JPA level.</p>
 *
 * <p><b>Backward Compatibility:</b> The {@code item_id} and {@code item_name} columns
 * maintain compatibility with the existing {@code InventoryCache} and
 * {@code CheckOutService} which use integer-based item IDs rather than the
 * {@code product_id} foreign key. Phase 2 will align these.</p>
 */
@Entity
@Table(name = "inventory",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_inventory_product", columnNames = "item_id")
    },
    indexes = {
        @Index(name = "idx_inventory_low_stock", columnList = "quantity, reorder_level"),
        @Index(name = "idx_inventory_warehouse", columnList = "warehouse")
    }
)
@NamedQueries({
    @NamedQuery(
        name = "Inventory.findByItemId",
        query = "SELECT i FROM Inventory i WHERE i.itemId = :itemId"
    ),
    @NamedQuery(
        name = "Inventory.findLowStock",
        query = "SELECT i FROM Inventory i WHERE i.quantity <= i.reorderLevel ORDER BY i.quantity ASC"
    ),
    @NamedQuery(
        name = "Inventory.findAll",
        query = "SELECT i FROM Inventory i ORDER BY i.itemId"
    ),
    @NamedQuery(
        name = "Inventory.findByWarehouse",
        query = "SELECT i FROM Inventory i WHERE i.warehouse = :warehouse ORDER BY i.itemName"
    )
})
public class Inventory implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "inventory_id")
    private Long inventoryId;

    @Column(name = "item_id", nullable = false)
    private Long itemId;

    @Column(name = "item_name", nullable = false, length = 255)
    private String itemName;

    @Column(name = "quantity", nullable = false)
    private Integer quantity = 0;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price = BigDecimal.ZERO;

    /**
     * Reserved quantity — items in shopping carts or pending orders.
     * Available stock = quantity - reserved.
     */
    @Column(name = "reserved", nullable = false)
    private Integer reserved = 0;

    @Column(name = "reorder_level", nullable = false)
    private Integer reorderLevel = 10;

    @Column(name = "warehouse", length = 100)
    private String warehouse = "PRIMARY";

    @Column(name = "last_restock")
    private LocalDateTime lastRestock;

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
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    // ========================================================================
    // Business Methods
    // ========================================================================

    /**
     * Returns the effectively available stock (total minus reserved).
     */
    public int getAvailableStock() {
        return quantity - reserved;
    }

    /**
     * Checks if current stock is at or below the reorder threshold.
     */
    public boolean isLowStock() {
        return quantity <= reorderLevel;
    }

    // ========================================================================
    // Constructors
    // ========================================================================

    public Inventory() {
        // Required by JPA specification
    }

    public Inventory(Long itemId, String itemName, Integer quantity, BigDecimal price) {
        this.itemId = itemId;
        this.itemName = itemName;
        this.quantity = quantity;
        this.price = price;
    }

    // ========================================================================
    // Business Key Equality (itemId is the unique business identifier)
    // ========================================================================

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Inventory inventory = (Inventory) o;
        return Objects.equals(itemId, inventory.itemId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(itemId);
    }

    @Override
    public String toString() {
        return "Inventory{itemId=" + itemId + ", name='" + itemName +
               "', qty=" + quantity + ", reserved=" + reserved +
               ", available=" + getAvailableStock() + ", warehouse='" + warehouse + "'}";
    }

    // ========================================================================
    // Getters and Setters
    // ========================================================================

    public Long getInventoryId() { return inventoryId; }
    public void setInventoryId(Long inventoryId) { this.inventoryId = inventoryId; }

    public Long getItemId() { return itemId; }
    public void setItemId(Long itemId) { this.itemId = itemId; }

    public String getItemName() { return itemName; }
    public void setItemName(String itemName) { this.itemName = itemName; }

    public Integer getQuantity() { return quantity; }
    public void setQuantity(Integer quantity) { this.quantity = quantity; }

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }

    public Integer getReserved() { return reserved; }
    public void setReserved(Integer reserved) { this.reserved = reserved; }

    public Integer getReorderLevel() { return reorderLevel; }
    public void setReorderLevel(Integer reorderLevel) { this.reorderLevel = reorderLevel; }

    public String getWarehouse() { return warehouse; }
    public void setWarehouse(String warehouse) { this.warehouse = warehouse; }

    public LocalDateTime getLastRestock() { return lastRestock; }
    public void setLastRestock(LocalDateTime lastRestock) { this.lastRestock = lastRestock; }

    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public Integer getVersion() { return version; }
}
