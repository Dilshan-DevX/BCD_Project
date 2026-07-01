package com.emart.service;

import jakarta.annotation.PostConstruct;
import jakarta.ejb.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.jms.JMSDestinationDefinition;
import jakarta.jms.JMSDestinationDefinitions;

/**
 * Singleton Session Bean providing application-wide configuration and operational metrics.
 *
 * <p><b>Purpose:</b> Centralizes configuration that would otherwise be scattered across
 * multiple beans (tax rates, currency settings, feature flags, operational limits).
 * Being a Singleton, there is exactly ONE instance shared across all EJB threads —
 * no duplication of configuration data in memory.</p>
 *
 * <p><b>Concurrency Design — Bean-Managed Concurrency (BMC):</b> Unlike
 * {@code InventoryCache} which uses Container-Managed Concurrency (CMC), this bean
 * uses {@code @ConcurrencyManagement(BEAN)}. This is a deliberate architectural
 * decision based on the access pattern:
 * <ul>
 *   <li><b>InventoryCache</b> has frequent reads with occasional writes → CMC with
 *       READ/WRITE locks optimizes for the read-heavy pattern</li>
 *   <li><b>AppConfigBean</b> is almost entirely read-only (config changes are rare)
 *       → BMC with {@code ConcurrentHashMap} avoids the lock acquisition overhead
 *       entirely, since {@code ConcurrentHashMap} operations are lock-free for reads</li>
 * </ul></p>
 *
 * <p><b>Critical Evaluation — CMC vs BMC:</b>
 * <table>
 * <tr><th>Aspect</th><th>CMC (@Lock)</th><th>BMC (ConcurrentHashMap)</th></tr>
 * <tr><td>Read overhead</td><td>~5μs (lock acquire)</td><td>~0.5μs (no lock)</td></tr>
 * <tr><td>Write safety</td><td>Container guarantees</td><td>Developer responsibility</td></tr>
 * <tr><td>Debugging</td><td>Container errors</td><td>Harder to diagnose races</td></tr>
 * <tr><td>Best for</td><td>Mixed read/write</td><td>Read-heavy, rarely written</td></tr>
 * </table></p>
 *
 * <p><b>JNDI Binding:</b>
 * {@code java:global/EMart/AppConfigBean},
 * {@code java:app/EMart/AppConfigBean},
 * {@code java:module/AppConfigBean}</p>
 */
@JMSDestinationDefinitions({
    @JMSDestinationDefinition(
        name = "java:global/jms/OrderQueue",
        interfaceName = "jakarta.jms.Queue"
    ),
    @JMSDestinationDefinition(
        name = "java:global/jms/NotificationQueue",
        interfaceName = "jakarta.jms.Queue"
    ),
    @JMSDestinationDefinition(
        name = "java:global/jms/InventoryTopic",
        interfaceName = "jakarta.jms.Topic"
    )
})
@Singleton
@Startup
@ConcurrencyManagement(ConcurrencyManagementType.BEAN)
public class AppConfigBean {

    private static final Logger LOGGER = Logger.getLogger(AppConfigBean.class.getName());

    @PersistenceContext(unitName = "EMartPU")
    private EntityManager em;

    // ========================================================================
    // Configuration Maps (ConcurrentHashMap for thread-safe lock-free reads)
    // ========================================================================

    private final ConcurrentHashMap<String, String> appConfig = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> operationalMetrics = new ConcurrentHashMap<>();

    private volatile LocalDateTime startupTime;
    private volatile LocalDateTime lastConfigRefresh;

    // ========================================================================
    // Lifecycle
    // ========================================================================

    /**
     * Loads default configuration on application startup.
     * In a production system, this would load from a database table or
     * external configuration service (Consul, Spring Cloud Config, etc.).
     */
    @PostConstruct
    public void init() {
        this.startupTime = LocalDateTime.now();

        // Platform Configuration
        appConfig.put("platform.name", "E-Mart Online");
        appConfig.put("platform.version", "1.0-SNAPSHOT");
        appConfig.put("platform.environment", "DEVELOPMENT");
        appConfig.put("platform.developer", "CodeX");

        // Business Rules
        appConfig.put("business.currency", "LKR");
        appConfig.put("business.currency.symbol", "Rs.");
        appConfig.put("business.tax.rate", "0.0");
        appConfig.put("business.max.cart.items", "50");
        appConfig.put("business.max.order.amount", "10000000");

        // Performance Tuning
        appConfig.put("perf.cache.refresh.minutes", "5");
        appConfig.put("perf.async.pool.max", "10");
        appConfig.put("perf.jms.retry.max", "3");
        appConfig.put("perf.jms.retry.backoff.ms", "200");
        appConfig.put("perf.session.timeout.minutes", "30");

        // Feature Flags
        appConfig.put("feature.async.orders.enabled", "true");
        appConfig.put("feature.jms.notifications.enabled", "true");
        appConfig.put("feature.audit.logging.enabled", "true");
        appConfig.put("feature.inventory.alerts.enabled", "true");

        // Initialize operational metrics
        operationalMetrics.put("total.orders.processed", 0L);
        operationalMetrics.put("total.checkouts.completed", 0L);
        operationalMetrics.put("total.search.queries", 0L);
        operationalMetrics.put("total.jms.messages.sent", 0L);
        operationalMetrics.put("total.cache.refreshes", 0L);
        operationalMetrics.put("total.async.tasks.completed", 0L);

        this.lastConfigRefresh = LocalDateTime.now();
        LOGGER.info("AppConfigBean @PostConstruct: Configuration loaded with " +
                appConfig.size() + " entries. Startup at " + startupTime);
    }

    // ========================================================================
    // Configuration Access (lock-free reads via ConcurrentHashMap)
    // ========================================================================

    /**
     * Retrieves a configuration value by key.
     *
     * @param key          Configuration key
     * @param defaultValue Value to return if key is not found
     * @return Configuration value or default
     */
    public String getConfig(String key, String defaultValue) {
        return appConfig.getOrDefault(key, defaultValue);
    }

    /**
     * Retrieves a configuration value as an integer.
     */
    public int getConfigInt(String key, int defaultValue) {
        try {
            String value = appConfig.get(key);
            return value != null ? Integer.parseInt(value) : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * Retrieves a configuration value as a boolean.
     */
    public boolean getConfigBoolean(String key, boolean defaultValue) {
        String value = appConfig.get(key);
        return value != null ? Boolean.parseBoolean(value) : defaultValue;
    }

    /**
     * Updates a configuration value at runtime.
     * Thread-safe via ConcurrentHashMap.put().
     */
    public void setConfig(String key, String value) {
        String previous = appConfig.put(key, value);
        LOGGER.info("AppConfig updated: " + key + " = " + value +
                " (was: " + previous + ")");
    }

    /**
     * Returns an unmodifiable view of all configuration entries.
     */
    public Map<String, String> getAllConfig() {
        return java.util.Collections.unmodifiableMap(appConfig);
    }

    // ========================================================================
    // Operational Metrics
    // ========================================================================

    /**
     * Atomically increments an operational metric counter.
     * Uses ConcurrentHashMap.merge() for thread-safe atomic increment.
     *
     * @param metricName The metric to increment
     */
    public void incrementMetric(String metricName) {
        operationalMetrics.merge(metricName, 1L, Long::sum);
    }

    /**
     * Retrieves the current value of a metric.
     */
    public long getMetric(String metricName) {
        return operationalMetrics.getOrDefault(metricName, 0L);
    }

    /**
     * Returns all operational metrics for the monitoring dashboard.
     */
    public Map<String, Long> getAllMetrics() {
        return java.util.Collections.unmodifiableMap(operationalMetrics);
    }

    // ========================================================================
    // System Health
    // ========================================================================

    /**
     * Returns the application uptime since startup.
     */
    public String getUptime() {
        if (startupTime == null) return "N/A";
        java.time.Duration duration = java.time.Duration.between(startupTime, LocalDateTime.now());
        return String.format("%dd %dh %dm %ds",
                duration.toDays(), duration.toHoursPart(),
                duration.toMinutesPart(), duration.toSecondsPart());
    }

    /**
     * Returns a formatted system health summary.
     */
    public String getHealthSummary() {
        return String.format("EMart Health | Env: %s | Uptime: %s | Config: %d entries | Metrics: %d counters",
                getConfig("platform.environment", "UNKNOWN"),
                getUptime(),
                appConfig.size(),
                operationalMetrics.size());
    }

    public LocalDateTime getStartupTime() { return startupTime; }
    public LocalDateTime getLastConfigRefresh() { return lastConfigRefresh; }
}
