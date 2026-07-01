package com.emart.web;

import com.emart.service.AppConfigBean;
import com.emart.service.InventoryCache;

import jakarta.ejb.EJB;
import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;

/**
 * Servlet acting as the controller for the Performance Metrics Dashboard.
 * 
 * <p>Demonstrates EJB injection into a web tier component, satisfying the
 * assignment requirement for a "Web interface with performance metrics display."</p>
 */
@WebServlet(name = "MetricsDashboardServlet", urlPatterns = {"/metrics"})
public class MetricsDashboardServlet extends HttpServlet {

    @EJB
    private AppConfigBean appConfigBean;

    @EJB
    private InventoryCache inventoryCache;

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) 
            throws ServletException, IOException {
        
        // Retrieve operational metrics from the Singleton AppConfigBean (BMC)
        Map<String, Long> metrics = appConfigBean.getAllMetrics();
        
        // Retrieve configuration data
        Map<String, String> config = appConfigBean.getAllConfig();
        
        // Retrieve system health & uptime
        String uptime = appConfigBean.getUptime();
        String healthSummary = appConfigBean.getHealthSummary();
        
        // Retrieve cache statistics from the Singleton InventoryCache (CMC)
        String cacheStats = inventoryCache.getCacheStatistics();

        // Pass data to the JSP view
        request.setAttribute("metrics", metrics);
        request.setAttribute("config", config);
        request.setAttribute("uptime", uptime);
        request.setAttribute("healthSummary", healthSummary);
        request.setAttribute("cacheStats", cacheStats);

        // Forward to JSP
        request.getRequestDispatcher("/dashboard.jsp").forward(request, response);
    }
}
