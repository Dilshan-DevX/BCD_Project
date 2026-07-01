package com.emart.api;

import com.emart.service.*;
import jakarta.ejb.EJB;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@WebServlet("/dashboard")
public class DashboardServlet extends HttpServlet {

    @EJB
    private CheckOutService checkOutService;

    @EJB
    private OrderService orderService;

    @EJB
    private ProductSearchService productSearchService;

    @EJB
    private InventoryCache inventoryCache;

    private static final AtomicInteger totalSimulatedRequests = new AtomicInteger(0);
    private static final AtomicInteger successfulSimulations = new AtomicInteger(0);
    private static final AtomicInteger failedSimulations = new AtomicInteger(0);

    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("text/html");
        PrintWriter out = response.getWriter();

        HttpSession session = request.getSession();
        ShoppingCartBean cart = (ShoppingCartBean) session.getAttribute("cart");

        if (cart == null) {
            cart = new ShoppingCartBean();
            session.setAttribute("cart", cart);
        }

        String action = request.getParameter("action");
        String searchKeyword = request.getParameter("search");

        String itemIdParam = request.getParameter("itemId");
        String qtyParam = request.getParameter("qty");
        String customerEmail = request.getParameter("email");

        if (customerEmail == null || customerEmail.isEmpty()) {
            customerEmail = "customer@EMart.com";
        }

        int itemId = (itemIdParam != null) ? Integer.parseInt(itemIdParam) : 1;
        int qty = (qtyParam != null) ? Integer.parseInt(qtyParam) : 1;

        long startTime = System.currentTimeMillis();
        String executionMeta = "N/A";

        if ("add".equals(action)) {
            cart.addItem(itemId, qty);
            executionMeta = "Stateful Cart Update (Item ID: " + itemId + "): " + (System.currentTimeMillis() - startTime) + "ms";
        } else if ("quickbuy".equals(action)) {
            orderService.placeOrder(itemId, qty, customerEmail);
            executionMeta = "Asynchronous JMS Handshake: " + (System.currentTimeMillis() - startTime) + "ms (<5ms Non-blocking!)";
        } else if ("checkout".equals(action)) {
            String res = checkOutService.checkoutCart(cart.getItems(), customerEmail);
            if (res.contains("SUCCESS")) {
                cart.clearCart();
            }
            executionMeta = "DB Transaction Executed: " + (System.currentTimeMillis() - startTime) + "ms | Result: " + res;
        } else if ("simulate".equals(action)) {
            runConcurrencySimulation(itemId);
            executionMeta = "High-Concurrency Simulation Triggered for Item ID: " + itemId;
        }

        out.println("<html><head><title>EMart Enterprise Dashboard</title>");
        out.println("<style>");
        out.println("body { font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif; background-color: #f4f6f9; margin: 0; padding: 20px; }");
        out.println(".container { max-width: 1200px; margin: auto; }");
        out.println(".header { background: linear-gradient(135deg, #1e3c72, #2a5298); color: white; padding: 20px; border-radius: 10px; margin-bottom: 20px; text-align: center; box-shadow: 0 4px 6px rgba(0,0,0,0.1); }");
        out.println(".grid { display: grid; grid-template-columns: 1fr 1fr; gap: 20px; }");
        out.println(".card { background: white; padding: 20px; border-radius: 10px; box-shadow: 0 2px 4px rgba(0,0,0,0.05); border-left: 5px solid #2a5298; margin-bottom: 10px; }");
        out.println(".card.metrics { border-left-color: #e67e22; }");
        out.println(".btn { display: inline-block; background: #2a5298; color: white; padding: 8px 12px; text-decoration: none; border-radius: 5px; margin: 5px 0; font-weight: bold; font-size: 12px;}");
        out.println(".btn-orange { background: #e67e22; } .btn-green { background: #27ae60; }");
        out.println("table { width: 100%; border-collapse: collapse; margin-top: 10px; }");
        out.println("th, td { border: 1px solid #ddd; padding: 8px; text-align: left; }");
        out.println("th { background-color: #f2f2f2; }");
        out.println(".badge { background: #27ae60; color: white; padding: 3px 8px; border-radius: 10px; font-size: 12px; }");
        out.println("</style></head><body>");

        out.println("<div class='container'>");
        out.println("<div class='header'><h1>EMart Modernization & Performance Portal</h1><p>Jakarta EE Enterprise Architecture Active</p></div>");

        out.println("<div class='card' style='border-left-color: #9b59b6;'>");
        out.println("<h3>👤 Customer Session Configuration</h3>");
        out.println("<form method='GET' action='dashboard'>");
        out.println("Active Customer Email: <input type='email' name='email' value='" + customerEmail + "' style='padding:6px; width:300px; border-radius:5px; border:1px solid #ccc;' /> ");
        out.println("<input type='submit' value='Update Profile' class='btn'/>");
        out.println("</form></div>");

        out.println("<div class='grid'>");

        out.println("<div class='card'>");
        out.println("<h2>🔍 Product Discovery & Quick Actions</h2>");
        out.println("<form method='GET' action='dashboard'>");
        out.println("<input type='hidden' name='email' value='" + customerEmail + "'/>");
        out.println("<input type='text' name='search' placeholder='Search item...' value='" + (searchKeyword != null ? searchKeyword : "") + "' style='padding: 8px; width: 65%; border-radius: 5px; border: 1px solid #ccc;'/> ");
        out.println("<input type='submit' value='Search' class='btn' style='cursor:pointer;'/>");
        out.println("</form>");

        if (searchKeyword != null && !searchKeyword.isEmpty()) {
            List<Product> results = productSearchService.searchProducts(searchKeyword);
            out.println("<ul>");
            for (Product p : results) {
                out.println("<li><b>" + p.getItemName() + "</b> (ID: " + p.getItemId() + ") - <span style='color:#e67e22; font-weight:bold;'>Rs. " + p.getPrice() + "</span><br/>");
                out.println("<a href='dashboard?action=add&itemId=" + p.getItemId() + "&qty=1&email=" + customerEmail + "' class='btn btn-green'>🛒 Add to Cart</a> ");
                out.println("<a href='dashboard?action=quickbuy&itemId=" + p.getItemId() + "&qty=1&email=" + customerEmail + "' class='btn'>⚡ Fast Buy Now</a> ");
                out.println("<a href='dashboard?action=simulate&itemId=" + p.getItemId() + "' class='btn' style='background:#c0392b;'>🔥 Stress Test This</a>");
                out.println("</li><hr style='border: 0.5px solid #eee;'/>");
            }
            out.println("</ul>");
        } else {
            out.println("<p style='color: #7f8c8d;'>Enter keyword (e.g., 'Asus') to discover products.</p>");
        }
        out.println("</div>");

        out.println("<div class='card'>");
        out.println("<h2>🛒 Stateful Shopping Cart Session</h2>");
        out.println("<p>Active Session ID: <span style='font-family:monospace; color:#7f8c8d;'>" + session.getId() + "</span></p>");
        out.println("<table><tr><th>Item ID</th><th>Selected Qty</th></tr>");

        Map<Integer, Integer> cartItems = cart.getItems();
        if (!cartItems.isEmpty()) {
            for (Map.Entry<Integer, Integer> entry : cartItems.entrySet()) {
                out.println("<tr><td>Product ID: " + entry.getKey() + "</td><td><b>" + entry.getValue() + "</b></td></tr>");
            }
        } else {
            out.println("<tr><td colspan='2' style='color:#7f8c8d; text-align:center;'>Cart is empty</td></tr>");
        }
        out.println("</table><br/>");

        if (!cartItems.isEmpty()) {
            out.println("<a href='dashboard?action=checkout&email=" + customerEmail + "' class='btn btn-orange' style='width:94%; text-align:center;'>🔒 Proceed to ACID Checkout Transaction</a>");
        }
        out.println("</div>");

        out.println("<div class='card metrics'>");
        out.println("<h2>🗄️ RAM Singleton Cache Inventory Status</h2>");
        out.println("<table><tr><th>Item ID</th><th>RAM Cache Stock</th><th>Status</th></tr>");

        for (int i = 1; i <= 3; i++) {
            int currentRamStock = inventoryCache.getAvailableQuantity(i);
            out.println("<tr><td>Item ID " + i + "</td><td><b style='font-size:16px; color:#27ae60;'>" + currentRamStock + "</b> units</td><td><span class='badge'>Live</span></td></tr>");
        }
        out.println("</table>");
        out.println("</div>");

        out.println("<div class='card metrics'>");
        out.println("<h2>📊 Enterprise Metrics & Concurrency Test Suite</h2>");
        out.println("<p>Last Action Latency: <b style='color:#e67e22;'>" + executionMeta + "</b></p>");
        out.println("<hr style='border: 0.5px solid #eee;'/>");
        out.println("<h3>Simulate Extreme Concurrent Load</h3>");
        out.println("<table>");
        out.println("<tr><td>Total Simulated Request Injections:</td><td><b>" + totalSimulatedRequests.get() + "</b></td></tr>");
        out.println("<tr><td>Successful Decrements (Data Integrity):</td><td><b style='color:#27ae60;'>" + successfulSimulations.get() + "</b></td></tr>");
        out.println("<tr><td>Blocked Conflicts (Version Collisions Avoided):</td><td><b style='color:#e74c3c;'>" + failedSimulations.get() + "</b></td></tr>");
        out.println("</table>");
        out.println("</div>");

        out.println("</div>");
        out.println("</div>");
        out.println("</body></html>");
    }

    private void runConcurrencySimulation(int targetItemId) {
        int concurrentLoad = 50;
        ExecutorService executor = Executors.newFixedThreadPool(concurrentLoad);
        Map<Integer, Integer> simulatedCart = Map.of(targetItemId, 1);

        for (int i = 0; i < concurrentLoad; i++) {
            totalSimulatedRequests.incrementAndGet();
            executor.submit(() -> {
                String status = checkOutService.checkoutCart(simulatedCart, "simulated_user@EMart.com");
                if (status.contains("SUCCESS")) {
                    successfulSimulations.incrementAndGet();
                } else {
                    failedSimulations.incrementAndGet();
                }
            });
        }

        executor.shutdown();
        try {
            executor.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}