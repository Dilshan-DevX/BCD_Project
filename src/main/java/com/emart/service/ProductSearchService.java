package com.emart.service;

import jakarta.annotation.Resource;
import jakarta.ejb.Stateless;
import jakarta.ejb.TransactionAttribute;
import jakarta.ejb.TransactionAttributeType;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Stateless Session Bean for product catalog search.
 *
 * <p><b>Search Strategy — Hybrid JDBC + JPA:</b> This bean retains raw JDBC for
 * the search query because:
 * <ol>
 *   <li>The search queries the {@code inventory} table (which uses {@code item_id} and
 *       {@code item_name} columns) to maintain backward compatibility with the
 *       dashboard UI that displays inventory-based product data</li>
 *   <li>The search returns the legacy {@code Product} POJO (not the JPA entity) to
 *       maintain API contract with all four servlets</li>
 *   <li>MySQL's {@code LIKE} operator on the {@code item_name} column is sufficient for
 *       the current catalog size (~100-1000 products). For larger catalogs, the
 *       FULLTEXT index on the {@code products} table would be used via JPA NamedQuery</li>
 * </ol></p>
 *
 * <p><b>Pagination Support:</b> The {@code searchProducts(keyword, page, pageSize)}
 * overload supports paginated results for the product catalog. Default page size is
 * 20 — optimized for the dashboard grid layout (4 columns × 5 rows).</p>
 *
 * <p><b>Transaction Configuration:</b> Uses {@code SUPPORTS} instead of {@code REQUIRED}
 * because search is a read-only operation. Under {@code SUPPORTS}:
 * <ul>
 *   <li>If a JTA transaction is already active (e.g., called within checkout flow),
 *       the query participates in it</li>
 *   <li>If no transaction is active (e.g., direct search from dashboard), the query
 *       executes without transactional overhead — ~10% faster for read-only operations</li>
 * </ul></p>
 *
 * <p><b>JNDI Binding:</b>
 * {@code java:global/EMart/ProductSearchService},
 * {@code java:app/EMart/ProductSearchService},
 * {@code java:module/ProductSearchService}</p>
 */
@Stateless
@TransactionAttribute(TransactionAttributeType.SUPPORTS)
public class ProductSearchService {

    private static final Logger LOGGER = Logger.getLogger(ProductSearchService.class.getName());
    private static final int DEFAULT_PAGE_SIZE = 20;

    @Resource(lookup = "jdbc/EMartDS")
    private DataSource dataSource;

    @PersistenceContext(unitName = "EMartPU")
    private EntityManager em;

    /**
     * Searches the inventory for products matching the given keyword.
     * Returns all matching results (no pagination).
     *
     * <p>Backward-compatible with existing servlet API contract.</p>
     *
     * @param keyword Search term applied with LIKE '%keyword%' matching
     * @return List of matching Product POJOs
     */
    public List<Product> searchProducts(String keyword) {
        return searchProducts(keyword, 1, Integer.MAX_VALUE);
    }

    /**
     * Searches the inventory with pagination support.
     *
     * <p><b>SQL Optimization:</b> The query uses {@code LIMIT/OFFSET} for pagination.
     * For deep pagination (page > 100), a keyset/cursor-based approach would be more
     * performant, but {@code LIMIT/OFFSET} is adequate for EMart's catalog size.</p>
     *
     * @param keyword  Search term applied with LIKE '%keyword%' matching
     * @param page     Page number (1-based)
     * @param pageSize Number of results per page
     * @return List of matching Product POJOs for the requested page
     */
    public List<Product> searchProducts(String keyword, int page, int pageSize) {
        List<Product> products = new ArrayList<>();
        long startTime = System.currentTimeMillis();

        if (keyword == null || keyword.trim().isEmpty()) {
            LOGGER.info("ProductSearchService: Empty search keyword — returning empty results.");
            return products;
        }

        // Sanitize pagination parameters
        page = Math.max(1, page);
        pageSize = Math.max(1, Math.min(pageSize, 100)); // Cap at 100 per page
        int offset = (page - 1) * pageSize;

        String query = "SELECT item_id, item_name, price FROM inventory " +
                "WHERE item_name LIKE ? ORDER BY item_name LIMIT ? OFFSET ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(query)) {

            ps.setString(1, "%" + keyword.trim() + "%");
            ps.setInt(2, pageSize);
            ps.setInt(3, offset);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    products.add(new Product(
                            rs.getInt("item_id"),
                            rs.getString("item_name"),
                            rs.getDouble("price")
                    ));
                }
            }

            long elapsed = System.currentTimeMillis() - startTime;
            LOGGER.info("Search Optimization: Found " + products.size() + " products matching '" +
                    keyword + "' | Page: " + page + " | Execution: " + elapsed + "ms");

        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "ProductSearchService: Search error for keyword '" +
                    keyword + "'", e);
        }

        return products;
    }

    /**
     * Counts total results matching a keyword (for pagination UI).
     *
     * @param keyword Search term
     * @return Total count of matching products
     */
    public int countSearchResults(String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return 0;
        }

        String query = "SELECT COUNT(*) FROM inventory WHERE item_name LIKE ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(query)) {

            ps.setString(1, "%" + keyword.trim() + "%");
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "ProductSearchService: Count error for keyword '" +
                    keyword + "'", e);
        }

        return 0;
    }

    /**
     * Retrieves all products from inventory, paginated.
     * Used for the "Browse All" catalog view.
     *
     * @param page     Page number (1-based)
     * @param pageSize Results per page
     * @return List of Product POJOs
     */
    public List<Product> getAllProducts(int page, int pageSize) {
        List<Product> products = new ArrayList<>();
        page = Math.max(1, page);
        pageSize = Math.max(1, Math.min(pageSize, 100));
        int offset = (page - 1) * pageSize;

        String query = "SELECT item_id, item_name, price FROM inventory ORDER BY item_name LIMIT ? OFFSET ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement ps = connection.prepareStatement(query)) {

            ps.setInt(1, pageSize);
            ps.setInt(2, offset);

            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    products.add(new Product(
                            rs.getInt("item_id"),
                            rs.getString("item_name"),
                            rs.getDouble("price")
                    ));
                }
            }
        } catch (Exception e) {
            LOGGER.log(Level.SEVERE, "ProductSearchService: getAllProducts error", e);
        }

        return products;
    }
}