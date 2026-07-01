package com.emart.entity;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Category entity supporting hierarchical product categorization.
 *
 * <p><b>Design Decision:</b> Self-referencing foreign key ({@code parentId}) enables
 * subcategory nesting (e.g., "Laptops" → "Gaming Laptops", "Ultrabooks") without
 * requiring a separate closure table. This is sufficient for EMart's shallow
 * hierarchy (max 3 levels). For deep trees (10+ levels), an adjacency list with
 * a materialized path or nested-set model would be more performant.</p>
 *
 * <p><b>Critical Evaluation:</b> The self-referencing approach trades recursive query
 * cost (MySQL 8.0+ CTEs mitigate this) for schema simplicity. At EMart's scale
 * (~50 categories), the performance impact is negligible.</p>
 */
@Entity
@Table(name = "categories",
    indexes = {
        @Index(name = "idx_category_parent", columnList = "parent_id"),
        @Index(name = "idx_category_name", columnList = "name")
    }
)
@NamedQueries({
    @NamedQuery(
        name = "Category.findRootCategories",
        query = "SELECT c FROM Category c WHERE c.parent IS NULL AND c.isActive = true ORDER BY c.displayOrder"
    ),
    @NamedQuery(
        name = "Category.findByParent",
        query = "SELECT c FROM Category c WHERE c.parent.categoryId = :parentId AND c.isActive = true ORDER BY c.displayOrder"
    ),
    @NamedQuery(
        name = "Category.findByName",
        query = "SELECT c FROM Category c WHERE c.name = :name"
    )
})
public class Category implements Serializable {

    private static final long serialVersionUID = 1L;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /**
     * Self-referencing relationship for subcategory hierarchy.
     * FetchType.LAZY prevents N+1 query issues when loading category lists.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id", foreignKey = @ForeignKey(name = "fk_category_parent"))
    private Category parent;

    /**
     * Child categories loaded lazily. Use JPQL JOIN FETCH when tree
     * traversal is explicitly needed to avoid the N+1 problem.
     */
    @OneToMany(mappedBy = "parent", fetch = FetchType.LAZY, cascade = CascadeType.ALL)
    private List<Category> children = new ArrayList<>();

    @Column(name = "display_order", nullable = false)
    private Integer displayOrder = 0;

    @Column(name = "is_active", nullable = false)
    private Boolean isActive = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    // ========================================================================
    // Lifecycle Callbacks
    // ========================================================================

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    // ========================================================================
    // Constructors
    // ========================================================================

    public Category() {
        // Required by JPA specification
    }

    public Category(String name, String description) {
        this.name = name;
        this.description = description;
    }

    public Category(String name, String description, Category parent) {
        this.name = name;
        this.description = description;
        this.parent = parent;
    }

    // ========================================================================
    // Business Key Equality (name is unique per parent level)
    // ========================================================================

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Category category = (Category) o;
        return Objects.equals(name, category.name);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name);
    }

    @Override
    public String toString() {
        return "Category{id=" + categoryId + ", name='" + name + "', parent=" +
               (parent != null ? parent.getName() : "ROOT") + "}";
    }

    // ========================================================================
    // Getters and Setters
    // ========================================================================

    public Long getCategoryId() { return categoryId; }
    public void setCategoryId(Long categoryId) { this.categoryId = categoryId; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public Category getParent() { return parent; }
    public void setParent(Category parent) { this.parent = parent; }

    public List<Category> getChildren() { return children; }
    public void setChildren(List<Category> children) { this.children = children; }

    public Integer getDisplayOrder() { return displayOrder; }
    public void setDisplayOrder(Integer displayOrder) { this.displayOrder = displayOrder; }

    public Boolean getIsActive() { return isActive; }
    public void setIsActive(Boolean isActive) { this.isActive = isActive; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}
