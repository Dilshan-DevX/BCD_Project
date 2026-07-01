# Phase 1: System Architecture Design & Database Schema

## E-Mart Online — Enterprise E-Commerce Platform Modernization

**Document Version:** 1.0  
**Platform:** Jakarta EE 10 / WildFly 27+ / MySQL 8.0 / Hibernate ORM 6.x  
**Target Scale:** 10,000+ Concurrent Users  
**Development Umbrella:** CodeX

---

## 1. System Architecture Overview

### 1.1 Layered Architecture Design

E-Mart Online employs a **strict four-tier layered architecture** that enforces separation of concerns, testability, and independent scalability of each layer. Each tier communicates exclusively with its immediate adjacent tier, preventing architecture erosion and circular dependencies.

```mermaid
graph TB
    subgraph "Presentation Tier"
        S1["DashboardServlet"]
        S2["CheckOutTestServlet"]
        S3["OrderTestServlet"]
        S4["ProductSearchTestServlet"]
    end

    subgraph "Business Logic Tier (EJB Container)"
        direction TB
        SF["ShoppingCartBean<br/>(Stateful)"]
        SL1["OrderService<br/>(Stateless + @Async)"]
        SL2["CheckOutService<br/>(Stateless)"]
        SL3["ProductSearchService<br/>(Stateless)"]
        SG["InventoryCache<br/>(Singleton + @Startup)"]
        MDB["OrderProcessorMDB<br/>(Message-Driven)"]
    end

    subgraph "Messaging Tier (JMS)"
        Q1["OrderQueue<br/>(Point-to-Point)"]
        T1["InventoryTopic<br/>(Pub/Sub)"]
        Q2["NotificationQueue<br/>(Point-to-Point)"]
    end

    subgraph "Persistence Tier"
        JPA["Hibernate ORM 6.x<br/>(JPA Provider)"]
        DS["WildFly Connection Pool<br/>(min:20 / max:100)"]
        DB[("MySQL 8.0<br/>InnoDB / utf8mb4")]
    end

    S1 --> SF
    S1 --> SL1
    S1 --> SL2
    S1 --> SL3
    S1 --> SG
    S2 --> SL2
    S3 --> SL1
    S4 --> SL3

    SL1 --> SG
    SL1 --> Q1
    SL2 --> SG
    MDB --> Q1

    SF -.-> JPA
    SL1 -.-> JPA
    SL2 -.-> JPA
    SL3 -.-> JPA
    SG -.-> JPA
    MDB -.-> JPA

    JPA --> DS
    DS --> DB
```

### 1.2 Tier Responsibilities

| Tier | Components | Responsibility | Scaling Strategy |
|------|-----------|----------------|-----------------|
| **Presentation** | Servlets, JSP/JSF (future) | HTTP request/response handling, session management | Horizontal (load balancer) |
| **Business Logic** | EJB Session Beans, MDBs | Domain logic, transaction management, async processing | EJB container thread pools |
| **Messaging** | JMS Queues/Topics | Asynchronous decoupling, event distribution | ActiveMQ Artemis clustering |
| **Persistence** | JPA/Hibernate, Connection Pool | ORM, query optimization, connection management | Read replicas, sharding |

### 1.3 Component Interaction Flow — Order Processing

```mermaid
sequenceDiagram
    participant C as Client Browser
    participant DS as DashboardServlet
    participant OS as OrderService (Stateless)
    participant IC as InventoryCache (Singleton)
    participant JMS as OrderQueue (JMS)
    participant MDB as OrderProcessorMDB
    participant DB as MySQL Database

    C->>DS: GET /dashboard?action=quickbuy&itemId=1&qty=1
    DS->>OS: placeOrder(1, 1, "user@mail.com")
    Note over OS: @Asynchronous — returns Future immediately
    DS-->>C: HTTP 200 (non-blocking response)

    OS->>IC: getAvailableQuantity(1)
    IC-->>OS: 50 (from ConcurrentHashMap)

    alt Stock Available
        OS->>IC: updateStock(1, 49)
        IC->>DB: UPDATE inventory SET quantity=49
        OS->>JMS: send(orderPayload)
        JMS->>MDB: onMessage(orderPayload)
        MDB->>DB: INSERT INTO orders (...)
        MDB->>DB: UPDATE inventory (version check)
        Note over MDB: ACID transaction with<br/>optimistic locking
    else Out of Stock
        OS-->>DS: AsyncResult("FAILED: Out of stock")
    end
```

---

## 2. Database Schema Design

### 2.1 Entity-Relationship Diagram

```mermaid
erDiagram
    CUSTOMERS ||--o{ ORDERS : places
    CUSTOMERS ||--o| SHOPPING_CART : has
    CATEGORIES ||--o{ CATEGORIES : "parent of"
    CATEGORIES ||--o{ PRODUCTS : contains
    PRODUCTS ||--o| INVENTORY : "tracked by"
    ORDERS ||--|{ ORDER_ITEMS : contains
    PRODUCTS ||--o{ ORDER_ITEMS : "referenced in"
    SHOPPING_CART ||--|{ CART_ITEMS : contains
    PRODUCTS ||--o{ CART_ITEMS : "added to"

    CUSTOMERS {
        bigint customer_id PK
        varchar email UK
        varchar password_hash
        varchar first_name
        varchar last_name
        enum status
        int version
    }

    CATEGORIES {
        bigint category_id PK
        varchar name
        bigint parent_id FK
        int display_order
        boolean is_active
    }

    PRODUCTS {
        bigint product_id PK
        varchar sku UK
        varchar name
        decimal price
        bigint category_id FK
        enum status
        int version
    }

    INVENTORY {
        bigint inventory_id PK
        bigint item_id UK
        varchar item_name
        int quantity
        decimal price
        int reserved
        int reorder_level
        int version
    }

    ORDERS {
        bigint order_id PK
        bigint customer_id FK
        varchar customer_email
        decimal total_amount
        enum status
        int version
    }

    ORDER_ITEMS {
        bigint order_item_id PK
        bigint order_id FK
        bigint product_id FK
        varchar product_name
        int quantity
        decimal unit_price
        decimal subtotal
    }

    SHOPPING_CART {
        bigint cart_id PK
        bigint customer_id FK
    }

    CART_ITEMS {
        bigint cart_item_id PK
        bigint cart_id FK
        bigint product_id FK
        int quantity
    }

    AUDIT_LOG {
        bigint audit_id PK
        varchar entity_type
        bigint entity_id
        enum action
        json old_value
        json new_value
        varchar performed_by
    }
```

### 2.2 Index Strategy & Performance Analysis

| Table | Index | Columns | Query Pattern Optimized | Type |
|-------|-------|---------|------------------------|------|
| `products` | `ft_product_search` | `name, description` | `ProductSearchService.searchProducts()` | FULLTEXT |
| `products` | `idx_product_category_status` | `category_id, status` | Category browsing with active filter | Composite B-Tree |
| `inventory` | `uq_inventory_product` | `item_id` | `InventoryCache.getAvailableQuantity()` | Unique B-Tree |
| `inventory` | `idx_inventory_low_stock` | `quantity, reorder_level` | Low-stock alert dashboard queries | Composite B-Tree |
| `orders` | `idx_order_customer_date` | `customer_id, created_at DESC` | "My Orders" page (sorted by date) | Composite B-Tree |
| `orders` | `idx_order_status` | `status` | Admin order management filtering | B-Tree |
| `customers` | `uq_customer_email` | `email` | Login/authentication lookups | Unique B-Tree |
| `audit_log` | `idx_audit_entity` | `entity_type, entity_id` | Entity-specific audit history | Composite B-Tree |

**Critical Analysis — Index Trade-offs:**
- Each index adds ~10-20% overhead to INSERT/UPDATE operations on that table. For the `inventory` table (highest write contention), we deliberately limit indexes to only the essential `item_id` unique constraint and the `low_stock` composite, avoiding over-indexing on the hottest write path.
- The FULLTEXT index on `products` enables MySQL's natural language search mode, which is significantly faster than `LIKE '%keyword%'` queries (which cannot use B-Tree indexes due to the leading wildcard).

### 2.3 Concurrency Control Strategy

```mermaid
graph LR
    subgraph "Optimistic Locking Flow"
        R["READ: SELECT quantity, version<br/>FROM inventory<br/>WHERE item_id = 1"]
        U["UPDATE: SET quantity = quantity - 1,<br/>version = version + 1<br/>WHERE item_id = 1<br/>AND version = 5"]
        C{Rows Updated?}
        S["SUCCESS:<br/>Proceed with order"]
        F["RETRY:<br/>Re-read and try again"]

        R --> U --> C
        C -->|"= 1"| S
        C -->|"= 0"| F
        F --> R
    end
```

**Why Optimistic over Pessimistic Locking:**
1. **Throughput:** Optimistic locking (version-check UPDATE) allows concurrent reads without blocking. Under 10,000+ users, pessimistic locking (`SELECT ... FOR UPDATE`) would create severe bottlenecks on inventory rows.
2. **Deadlock Avoidance:** Pessimistic locks risk deadlocks when multiple orders try to lock multiple inventory rows in different sequences. Optimistic locking eliminates this risk entirely.
3. **Conflict Rate:** For EMart's catalog (~100-1000 products), the probability of two users purchasing the *exact same product* in the *same millisecond* is low (~0.1%). Optimistic locking's retry cost is thus minimal.

---

## 3. Connection Pooling Architecture

### 3.1 Pool Sizing Rationale

```mermaid
graph TB
    subgraph "WildFly Connection Pool"
        MIN["Minimum: 20 connections<br/>(warm pool, always available)"]
        MAX["Maximum: 100 connections<br/>(hard ceiling)"]
        IDLE["Idle Timeout: 10 minutes<br/>(reclaim unused connections)"]
        BLOCK["Blocking Timeout: 30 seconds<br/>(fail-fast under extreme load)"]
    end

    subgraph "MySQL Server"
        MC["max_connections = 200<br/>(100 app + 50 admin + 50 reserve)"]
        BP["innodb_buffer_pool = 2GB<br/>(hot data caching)"]
    end

    MIN --> MC
    MAX --> MC
```

### 3.2 Throughput Calculation

With the configured pool:
- **Average query latency:** 25ms (indexed reads), 50ms (writes with version check)
- **Connections available:** 100
- **Theoretical throughput:** 100 ÷ 0.025 = **4,000 reads/second** or 100 ÷ 0.050 = **2,000 writes/second**
- **Blended throughput (80% read / 20% write):** ~**3,600 operations/second**
- **At 10,000 concurrent users:** Each user generates ~0.1-0.3 DB operations/second (browsing pattern), requiring ~1,000-3,000 ops/sec — well within capacity.

---

## 4. JPA Entity Model — Design Decisions

### 4.1 Package Structure

```
com.emart
├── entity/              ← JPA entities (Phase 1)
│   ├── Customer.java
│   ├── Category.java
│   ├── Product.java
│   ├── Inventory.java
│   ├── Order.java
│   ├── OrderItem.java
│   └── AuditLog.java
├── service/             ← EJB session beans (Phase 2 enhancement)
│   ├── ShoppingCartBean.java      (Stateful)
│   ├── OrderService.java          (Stateless + @Async)
│   ├── CheckOutService.java       (Stateless)
│   ├── ProductSearchService.java  (Stateless)
│   ├── InventoryCache.java        (Singleton)
│   ├── OrderProcessorMDB.java     (Message-Driven)
│   └── Product.java               (Legacy POJO — to be deprecated)
└── api/                 ← Servlet endpoints
    ├── DashboardServlet.java
    ├── CheckOutTestServlet.java
    ├── OrderTestServlet.java
    └── ProductSearchTestServlet.java
```

### 4.2 Key Design Patterns

| Pattern | Application | Rationale |
|---------|------------|-----------|
| **Business Key Equality** | `Customer.equals()` on `email`, `Product.equals()` on `sku` | Surrogate ID equality breaks in detached JPA entities and across serialization boundaries |
| **Immutable Audit Trail** | `AuditLog` — INSERT-only, no setters for `auditId`/`performedAt` | Regulatory compliance (PCI-DSS, SOX) requires tamper-proof records |
| **Price Snapshots** | `OrderItem.unitPrice` captures price at purchase time | Product price changes must not alter historical order totals |
| **Lazy Loading** | All `@ManyToOne` and `@OneToMany` relationships | Prevents N+1 query explosions; explicit `JOIN FETCH` when needed |
| **Lifecycle Callbacks** | `@PrePersist`/`@PreUpdate` for timestamps | Ensures consistent audit timestamps without relying on caller discipline |

---

## 5. Non-Functional Requirements — Phase 1 Analysis

### 5.1 Performance

| Metric | Target | Phase 1 Mechanism |
|--------|--------|-------------------|
| Catalog page load | < 200ms | FULLTEXT index, Hibernate L2 cache on Products/Categories |
| Inventory check | < 5ms | Singleton ConcurrentHashMap (RAM) |
| Checkout transaction | < 500ms | Optimistic locking, JDBC batch size 25 |
| Connection acquisition | < 50ms | Pool pre-fill with 20 warm connections |

### 5.2 Scalability

| Dimension | Strategy |
|-----------|----------|
| Vertical | Connection pool max 100, MySQL innodb_buffer_pool tuning |
| Horizontal (read) | MySQL read replicas + L2 cache for product catalog |
| Horizontal (write) | Inventory table isolation reduces lock contention |
| Session | 30-min timeout + ~2KB/session = 10,000 sessions in ~20MB RAM |

### 5.3 Reliability

| Concern | Mitigation |
|---------|-----------|
| Data integrity | Optimistic locking (`@Version`), ACID transactions |
| Connection leaks | WildFly connection validation on checkout, exception sorter |
| Stale cache | Singleton cache refresh on inventory updates |
| Audit compliance | Immutable `audit_log` with JSON diff tracking |

---

## 6. Critical Evaluation — Architecture Limitations

### 6.1 Single-Point-of-Failure Risks
- **Single MySQL instance:** No built-in replication in Phase 1. Mitigation: MySQL Group Replication should be added for production.
- **Single WildFly instance:** No clustering. Stateful `ShoppingCartBean` will lose state if the server crashes. Mitigation: Phase 2 will add database-backed cart persistence.

### 6.2 Inventory Cache Consistency
The `InventoryCache` Singleton uses a `ConcurrentHashMap` that can diverge from the database if:
- An external process modifies inventory directly in MySQL
- A JVM crash occurs between cache update and DB commit

**Resolution Strategy:** Phase 3 introduces JMS `InventoryTopic` for event-driven cache invalidation, ensuring eventual consistency across all consumers.

### 6.3 Schema Evolution
Using `hibernate.hbm2ddl.auto = validate` ensures safety but requires manual migration scripts (Flyway/Liquibase recommended for production). Phase 1 uses raw SQL scripts; a migration framework should be introduced before the first production deployment.

---

*Document prepared under the CodeX development umbrella.*  
*Architecture Version: 1.0 | Last Updated: June 2026*
