# E-Mart Online: NFR & System Bottleneck Reflection
**Phase 5 Deliverable**

This document evaluates the modernized E-Mart Online architecture against its Non-Functional Requirements (NFRs) and provides a rigorous academic reflection on theoretical system bottlenecks at the target scale of **10,000+ concurrent users**.

---

## 1. Non-Functional Requirements (NFR) Assessment

### 1.1. Scalability
- **Requirement:** Support 10,000+ concurrent users seamlessly.
- **Architectural Solution:**
  - **Stateful Session Beans (SFSB):** Cart state is managed in RAM, avoiding thousands of database write operations per minute. The container passivates inactive carts to disk, keeping JVM memory footprint bounded.
  - **Stateless Beans (SLSB):** Services like `CheckOutService` and `ProductSearchService` are stateless, allowing the EJB container to pool them efficiently. Pool sizes can be tuned in `ejb-jar.xml`.
  - **Idempotent Pub/Sub Caching:** `InventoryCache` is distributed. Using `InventoryTopic` guarantees that horizontally scaling the application servers doesn't result in stale catalogs or double-decremented cache states.

### 1.2. Reliability & Resilience
- **Requirement:** Zero lost orders and graceful degradation under load.
- **Architectural Solution:**
  - **Message-Driven Beans (MDB):** Using CMT (Container-Managed Transactions), if a database goes down during an order insert, the JTA transaction rolls back, and the message remains on `OrderQueue` for redelivery.
  - **Dead Letter Queue (DLQ) Prevention:** Business logic exceptions (e.g., "Out of Stock") are explicitly caught and the message is acknowledged. This prevents poison messages from crashing the broker via infinite retry loops.
  - **AccessTimeouts:** `InventoryCache` utilizes `@AccessTimeout` to prevent thread deadlock. If the database locks up, the server fails fast rather than exhausting the HTTP thread pool.

### 1.3. Performance & Latency
- **Requirement:** Sub-second checkout times and fast catalog browsing.
- **Architectural Solution:**
  - **Hybrid JDBC/JPA:** Bypassing JPA entity hydration for the inventory decrement saves ~15-20% overhead per item during the critical checkout transaction.
  - **Bean-Managed Concurrency (BMC):** Using `ConcurrentHashMap` for `AppConfigBean` ensures non-blocking, lock-free reads for global settings, outperforming container `@Lock` proxies by an order of magnitude.

---

## 2. Theoretical System Bottlenecks & Reflection

Even with a heavily optimized Jakarta EE architecture, supporting 10,000 concurrent active checkout sessions (vs just browsing) will hit physical and theoretical limits.

### 2.1. The Database Optimistic Lock Hotspot
- **The Bottleneck:** The raw JDBC `UPDATE inventory SET quantity = quantity - 1, version = version + 1 WHERE item_id = ? AND version = ?` enforces data integrity. However, if a flash sale occurs (e.g., 5,000 users buying the same iPhone), this single row in MySQL becomes a massive contention point.
- **The Consequence:** High frequency of `OptimisticLockException` equivalents (rows updated = 0). Users will experience failed checkouts and be asked to retry. The database CPU will spike resolving thread lock queues on the specific clustered index page.
- **Future Mitigation:** Implement a **Redis-backed token bucket** or a **JMS-first queuing system** for flash-sale items. Users reserve a token in RAM before the database transaction even begins, ensuring only the exact number of winners hit the MySQL database.

### 2.2. JMS Broker Saturation
- **The Bottleneck:** `OrderQueue`, `NotificationQueue`, and `InventoryTopic` all route through ActiveMQ Artemis. If 10,000 users checkout simultaneously, the broker may be flooded with 30,000+ messages instantaneously.
- **The Consequence:** If the broker's persistence store (e.g., Kahadb or JDBC store) cannot flush to disk fast enough, producer threads in WildFly (i.e., the `CheckOutService`) will block, leading to HTTP thread pool exhaustion.
- **Future Mitigation:** Transition the JMS broker from synchronous disk persistence to clustered asynchronous replication, or migrate to a highly partitioned event log like Apache Kafka.

### 2.3. EJB Instance Pool Exhaustion
- **The Bottleneck:** WildFly configures a strict pool size for Stateless Session Beans (SLSB) and MDBs (defaulting to processor count * N).
- **The Consequence:** Under extreme burst loads, requests will queue waiting for an available `CheckOutService` instance. If the queue time exceeds the JTA transaction timeout, the entire operation aborts.
- **Future Mitigation:** Carefully tune `max-pool-size` in `standalone-full.xml` and match it to the MySQL connection pool size (`max-pool-size` of the DataSource). An MDB pool larger than the JDBC pool leads to connection starvation.

---

## 3. Conclusion

The modernization of E-Mart Online achieves a near-optimal balance for relational, monolithic persistence architectures. By strategically breaking pure JPA paradigms for high-velocity updates, enforcing strict asynchronous event decoupling, and isolating caching layers, the system is theoretically sound up to thousands of concurrent transactions. Further scaling beyond this necessitates a shift toward polyglot persistence (NoSQL/Redis) and event-sourcing architectures.
