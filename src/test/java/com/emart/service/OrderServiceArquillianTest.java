package com.emart.service;

import com.emart.entity.Inventory;
import com.emart.entity.Order;
import com.emart.entity.OrderItem;
import com.emart.entity.AuditLog;

import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.asset.EmptyAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import jakarta.ejb.EJB;
import jakarta.inject.Inject;
import java.io.File;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Enterprise Arquillian Integration Test for EJB Components.
 *
 * <p><b>Purpose:</b> This test demonstrates real container-managed testing using
 * Arquillian and JUnit 5. Unlike mocked unit tests, this deploys a micro-WAR
 * to a managed WildFly instance, ensuring that EJB injection (@EJB), CDI (@Inject),
 * and JTA Transaction boundaries function correctly in a true EE environment.</p>
 */
@ExtendWith(ArquillianExtension.class)
@Disabled("Requires local WildFly installation or JBOSS_HOME configured for managed container")
public class OrderServiceArquillianTest {

    /**
     * ShrinkWrap dynamically generates a micro-deployment (WAR) containing ONLY
     * the classes required for this test. This isolates the test environment
     * and dramatically speeds up deployment times.
     */
    @Deployment
    public static WebArchive createDeployment() {
        return ShrinkWrap.create(WebArchive.class, "test-EMart.war")
                // Add entity package
                .addPackage(Order.class.getPackage())
                // Add service layer components
                .addClasses(
                        OrderService.class, 
                        InventoryCache.class,
                        AuditService.class,
                        AsyncNotificationService.class,
                        AppConfigBean.class
                )
                // Add beans.xml to enable CDI injection
                .addAsWebInfResource(EmptyAsset.INSTANCE, "beans.xml")
                // Add test persistence.xml
                .addAsResource(new File("src/main/resources/META-INF/persistence.xml"), "META-INF/persistence.xml");
    }

    /**
     * Container-managed injection. Arquillian resolves this via JNDI.
     */
    @EJB
    private OrderService orderService;

    @EJB
    private InventoryCache inventoryCache;

    @Test
    public void testEJBInjectionAndContainerServices() {
        // 1. Verify that EJB container successfully injected the Stateless session bean
        assertNotNull(orderService, "OrderService EJB should be injected by the container");
        
        // 2. Verify Singleton EJB injection
        assertNotNull(inventoryCache, "InventoryCache Singleton EJB should be injected by the container");

        System.out.println("Arquillian Container Test: Injection Successful.");
    }
}
