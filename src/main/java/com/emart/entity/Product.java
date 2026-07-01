package com.emart.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Product entity representing items in the EMart catalog.
 *
 * <p><b>Design Decision — Price as BigDecimal:</b> Financial values use
 * {@code BigDecimal} mapped to {@code DECIMAL(12,2)} in MySQL. Using
 * {@code double} or {@code float} would introduce IEEE 754 floating-point
 * rounding errors (e.g., 0.1 + 0.2 ≠ 0.3), which is unacceptable in
 * financial calculations.</p>
 *
 * <p><b>Index Strategy:</b> Composite index on {@code (category_id, status)}
 * covers the most common query pattern: browsing active products in a category.
 * Full-text index on {@code (name, description)} powers the search feature.</p>
 *
 * <p><b>Separation from Inventory:</b> Products are read-heavy (catalog browsing),
 * while inventory is write-heavy (stock decrements). Separating them reduces
 * InnoDB row-lock contention under 10,000+ concurrent users.</p>
 */
@Entity
@Table(name = "products",
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_product_sku", columnNames = "sku")
    },
    indexes = {
        @Index(name = "idx_product_category_status", columnList = "category_id, status"),
        @Index(name = "idx_product_status", columnList = "status")
    }
)
@NamedQueries({
    @NamedQuery(
        name = "Product.findBySku",
        query = "SELECT p FROM Product p WHERE p.sku = :sku"
    ),
    @NamedQuery(
        name = "Product.findByCategory",
        query = "SELECT p FROM Product p WHERE p.category.categoryId = :categoryId AND p.status = 'ACTIVE' ORDER BY p.name"
    ),
    @NamedQuery(
        name = "Product.findAllActive",
        query = "SELECT p FROM Product p WHERE p.status = 'ACTIVE' ORDER BY p.createdAt DESC"
    ),
    @NamedQuery(
        name = "Product.searchByName",
        query = "SELECT p FROM Product p WHERE LOWER(p.name) LIKE LOWER(:keyword) AND p.status = 'ACTIVE'"
    )
})
public class Product implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "product_id")
    private Long productId;

    @Column(name = "sku", nullable = false, length = 50)
    private String sku;

    @Column(name = "name", nullable = false, length = 255)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "price", nullable = false, precision = 12, scale = 2)
    private BigDecimal price;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    /**
     * Category relationship with lazy loading.
     * Most product list queries don't need full category details;
     * JOIN FETCH is used in the specific queries that do.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id", foreignKey = @ForeignKey(name = "fk_product_category"))
    private Category category;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "ACTIVE";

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
    // Constructors
    // ========================================================================

    public Product() {
        // Required by JPA specification
    }

    public Product(String sku, String name, BigDecimal price) {
        this.sku = sku;
        this.name = name;
        this.price = price;
    }

    public Product(String sku, String name, String description, BigDecimal price, Category category) {
        this.sku = sku;
        this.name = name;
        this.description = description;
        this.price = price;
        this.category = category;
    }

    // ========================================================================
    // Business Key Equality (SKU is the unique business identifier)
    // ========================================================================

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Product product = (Product) o;
        return Objects.equals(sku, product.sku);
    }

    @Override
    public int hashCode() {
        return Objects.hash(sku);
    }

    @Override
    public String toString() {
        return "Product{id=" + productId + ", sku='" + sku + "', name='" + name +
               "', price=" + price + ", status='" + status + "'}";
    }

    // ========================================================================
    // Getters and Setters
    // ========================================================================

    public Long getProductId() { return productId; }
    public void setProductId(Long productId) { this.productId = productId; }

    public String getSku() { return sku; }
    public void setSku(String sku) { this.sku = sku; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }

    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }

    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public Integer getVersion() { return version; }
}
