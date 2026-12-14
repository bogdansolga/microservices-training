# Order Service

## Purpose
Manages order creation, tracking, and orchestration in the Epic Eats food delivery system. Demonstrates production-grade hexagonal architecture with event-driven communication.

## Architecture
**Pattern:** Hexagonal Architecture (Ports & Adapters)

```mermaid
graph TB
    subgraph "Inbound Adapters (Driving)"
        REST[RestInboundAdapter<br/>:8081/order]
        KAFKA_IN[MessagingInboundAdapter<br/>Kafka Consumer]
    end

    subgraph "Inbound Ports"
        REST_PORT[RestInboundPort]
        MSG_IN_PORT[MessagingInboundPort]
    end

    subgraph "Business Logic"
        ORDER_SVC[OrderService<br/>Core Domain Logic]
        ORDER_CLIENT[OrdersClient]
    end

    subgraph "Outbound Ports"
        PERSIST_PORT[PersistenceOutboundPort]
        MSG_OUT_PORT[MessagingOutboundPort]
    end

    subgraph "Outbound Adapters (Driven)"
        DB[(H2 Database<br/>Orders & OrderItems)]
        KAFKA_OUT[MessagingOutboundAdapter<br/>Kafka Producer]
    end

    REST --> REST_PORT
    KAFKA_IN --> MSG_IN_PORT
    REST_PORT --> ORDER_SVC
    MSG_IN_PORT --> ORDER_SVC
    ORDER_SVC --> ORDER_CLIENT
    ORDER_SVC --> PERSIST_PORT
    ORDER_SVC --> MSG_OUT_PORT
    PERSIST_PORT --> DB
    MSG_OUT_PORT --> KAFKA_OUT

    style ORDER_SVC fill:#e1f5ff
    style REST fill:#ffe1e1
    style KAFKA_IN fill:#ffe1e1
    style DB fill:#e1ffe1
    style KAFKA_OUT fill:#e1ffe1
```

### Inbound (Driving)
- **REST API** (`RestInboundAdapter`) - HTTP endpoints on port 8081
- **Kafka Consumer** (`MessagingInboundAdapter`) - Listens for events from other services

### Business Logic
- `OrderService` - Core order management logic
- `OrdersClient` - Integration with external services

### Outbound (Driven)
- **Database** (`PersistenceOutboundAdapter`) - H2 database via JPA
- **Kafka Producer** (`MessagingOutboundAdapter`) - Publishes order events

## Key Files

| File | Purpose |
|------|---------|
| `RestInboundAdapter.java` | REST endpoints for order operations |
| `OrderService.java` | Business logic and orchestration |
| `MessagingOutboundAdapter.java` | Event publishing to Kafka |
| `Order.java`, `OrderItem.java` | Domain entities |

## API Endpoints

```
POST   /order              - Create new order
GET    /order/{id}         - Get order by ID
GET    /orders             - List all orders
DELETE /order/{id}         - Delete order
```

## Events Published

- `OrderCreatedEvent` - When new order is created
- `OrderStatusUpdatedEvent` - When order status changes

## Events Consumed

- `PaymentCompletedEvent` - From billing-service
- `DeliveryAssignedEvent` - From delivery-service

## Resilience (readOrder)

`GET /order/{id}` composes the order with its customer (customer-service) and its payments (billing-service). Each
remote call carries the five Resilience4j annotations (`CustomerRestOutboundAdapter`, `BillingRestOutboundAdapter`),
one instance per service (`customerService`, `billingService` in `application.yml`). The aspects run in their default
order, outermost first:

```
Retry ( CircuitBreaker ( RateLimiter ( TimeLimiter ( Bulkhead ( the call ) ) ) ) )
```

- `@Bulkhead(type = THREADPOOL)` runs the call on its own pool; `@TimeLimiter` cuts each attempt (800 ms);
  `@RateLimiter` caps the calls (20/s); `@CircuitBreaker` counts each attempt and opens at 50% failures;
  `@Retry` (2 attempts) repeats the whole stack. A call returns `CompletableFuture`: the time limiter needs it.
- **One fallback, on `@Retry`.** A fallback on an inner aspect (as in the Resilience4j docs' example) turns the
  failure into a result: the retry never sees it and never retries.
- Retry only I/O errors, 5xx and timeouts; never a 4xx, an open breaker, a full bulkhead or a rate limit.
- A service that stays down: its fallback gives `null`, and the order comes back without that part, the service
  named in `unavailable`.

Try it: stop billing-service and call `GET /order/{id}` a few times; then `GET /actuator/circuitbreakers`.

## Health Probes (Kubernetes)

| Probe | Endpoint |
|-------|----------|
| `livenessProbe` | `GET /actuator/health/liveness` |
| `readinessProbe` | `GET /actuator/health/readiness` |

The breakers show in `/actuator/health`, not in the probe groups: a down dependency is no reason to restart this
service or to take it out of the load balancer.

## Running

```bash
# Start Kafka first (see docs/Kafka setup.md)
cd reference-services/order-service
mvn spring-boot:run
```

Access: http://localhost:8081

## Related Training Materials
- **Day 1 Exercise 2:** Analyzing hexagonal architecture layers
- **Day 2 Exercise 1:** REST API implementation
- **Day 3 Exercise 1:** Saga orchestration patterns
- **docs/03-service-communication.md:** System-wide message flows
