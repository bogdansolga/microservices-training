package net.safedata.microservices.training.order.service;

import net.safedata.microservices.training.dto.order.OrderDTO;
import net.safedata.microservices.training.message.command.order.ChargeOrderCommand;
import net.safedata.microservices.training.message.command.order.CreateOrderCommand;
import net.safedata.microservices.training.message.command.order.ProcessOrderCommand;
import net.safedata.microservices.training.message.event.customer.CustomerCreatedEvent;
import net.safedata.microservices.training.message.event.customer.CustomerUpdatedEvent;
import net.safedata.microservices.training.message.event.order.OrderChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderCreatedEvent;
import net.safedata.microservices.training.message.event.order.OrderDeliveredEvent;
import net.safedata.microservices.training.message.event.order.OrderNotChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderProcessedEvent;
import net.safedata.microservices.training.order.domain.model.Order;
import net.safedata.microservices.training.order.domain.model.OrderItem;
import net.safedata.microservices.training.order.domain.model.OrderStatus;
import net.safedata.microservices.training.order.dto.OrderDetailsDTO;
import net.safedata.microservices.training.order.dto.OrderSummaryDTO;
import net.safedata.microservices.training.order.inbound.port.MessagingInboundPort;
import net.safedata.microservices.training.order.inbound.port.RestInboundPort;
import net.safedata.microservices.training.order.outbound.port.MessagingOutboundPort;
import net.safedata.microservices.training.order.outbound.port.PersistenceOutboundPort;
import net.safedata.microservices.training.order.saga.CreateOrderSagaSteps;
import net.safedata.microservices.training.order.saga.OrderPlaced;
import org.axonframework.eventhandling.gateway.EventGateway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The order service: creates orders (each one through the {@link net.safedata.microservices.training.order.saga.CreateOrderSaga}),
 * runs the saga's steps ({@link CreateOrderSagaSteps}) and reads orders (the readOrder API composition, by the
 * {@link OrderComposer}).
 */
@Service
public class OrderService implements RestInboundPort, MessagingInboundPort, CreateOrderSagaSteps {

    private static final Logger LOGGER = LoggerFactory.getLogger(OrderService.class);

    private static final Random RANDOM = new Random(3000);

    // Sequential ID generators for realistic ID generation
    private static final AtomicLong MESSAGE_ID_COUNTER = new AtomicLong(1000);
    private static final AtomicLong EVENT_ID_COUNTER = new AtomicLong(5000);

    private final MessagingOutboundPort messagingOutboundPort;
    private final PersistenceOutboundPort persistenceOutboundPort;
    private final EventGateway sagaEvents;
    private final OrderComposer orderComposer;

    @Autowired
    public OrderService(final MessagingOutboundPort messagingOutboundPort,
                        final PersistenceOutboundPort persistenceOutboundPort,
                        final EventGateway sagaEvents,
                        final OrderComposer orderComposer) {
        this.messagingOutboundPort = messagingOutboundPort;
        this.persistenceOutboundPort = persistenceOutboundPort;
        this.sagaEvents = sagaEvents;
        this.orderComposer = orderComposer;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional(readOnly = false, propagation = Propagation.REQUIRED)
    public void saveInitialOrder() {
        Order order = new Order(1, RANDOM.nextInt(200));
        order.setStatus(OrderStatus.PAYED);

        OrderItem orderItem = new OrderItem();
        orderItem.setRestaurantId(RANDOM.nextInt(100));
        orderItem.setFoodId(RANDOM.nextLong(150));
        orderItem.setPrice(RANDOM.nextLong(200));
        orderItem.setName("Great pizza");
        orderItem.setDescription("A delicious pizza");

        order.setOrderItems(Set.of(orderItem));
        orderItem.setOrder(order);
        persistenceOutboundPort.save(order);
        LOGGER.info("The initial order was saved");
    }

    // creating an order received from a REST endpoint (UI, testing app etc)
    @Transactional
    public void createOrder(final OrderDTO orderDTO) {
        final long customerId = orderDTO.customerId();
        final long orderId = saveOrder(convertDTOIntoOrder(orderDTO));

        LOGGER.info("Creating an order for the customer with the ID {}, for {} items...", customerId,
                orderDTO.orderItems().size());
        startCreateOrderSaga(customerId, orderId, orderDTO.getOrderTotal());
    }

    // creating an order received from a messaging endpoint (upstream system, 3rd party application etc)
    @Transactional
    public void createOrder(final CreateOrderCommand createOrderCommand) {
        final long customerId = createOrderCommand.getCustomerId();
        LOGGER.info("Creating an order for the product '{}', for the customer with the ID {}...",
                createOrderCommand.getProductName(), customerId);

        final long orderId = saveOrder(convertCommandIntoOrder(createOrderCommand));
        startCreateOrderSaga(customerId, orderId, createOrderCommand.getOrderTotal());
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderSummaryDTO> getLatestOrders(final int limit) {
        return persistenceOutboundPort.findLatest(limit)
                                      .stream()
                                      .map(OrderService::toSummary)
                                      .toList();
    }

    // readOrder: the order from this service's database, composed with its customer and its payments
    @Override
    @Transactional(readOnly = true)
    public CompletableFuture<OrderDetailsDTO> getOrder(final long orderId) {
        final Order order = persistenceOutboundPort.findById(orderId)
                                                   .orElseThrow(() -> new OrderNotFoundException(orderId));
        return orderComposer.compose(toSummary(order));
    }

    // ---- the saga's events: the replies of the other services go to the saga, which decides the next step

    @Override
    public void handleOrderCharged(final OrderChargedEvent orderChargedEvent) {
        LOGGER.info("The order with the ID {} was charged, passing it to its saga", orderChargedEvent.getOrderId());
        sagaEvents.publish(orderChargedEvent);
    }

    @Override
    public void handleOrderNotCharged(final OrderNotChargedEvent orderNotChargedEvent) {
        LOGGER.warn("The order with the ID {} could not be charged, passing it to its saga",
                orderNotChargedEvent.getOrderId());
        sagaEvents.publish(orderNotChargedEvent);
    }

    @Override
    public void handleOrderProcessed(final OrderProcessedEvent orderProcessedEvent) {
        LOGGER.info("The order with the ID {} was processed by the restaurant, passing it to its saga",
                orderProcessedEvent.getOrderId());
        sagaEvents.publish(orderProcessedEvent);
    }

    // ---- the saga's steps (CreateOrderSagaSteps): each one a local transaction or a command

    @Override
    public void chargeOrder(final long customerId, final long orderId, final double orderTotal) {
        messagingOutboundPort.publishChargeOrderCommand(
                new ChargeOrderCommand(getNextMessageId(), customerId, orderId, orderTotal,
                        ChargeOrderCommand.Currency.EUR));
    }

    @Override
    @Transactional
    public void approveOrder(final long orderId) {
        updateStatus(orderId, OrderStatus.PAYED);
    }

    @Override
    public void processOrder(final long customerId, final long orderId, final double orderTotal) {
        messagingOutboundPort.publishProcessOrderCommand(
                new ProcessOrderCommand(customerId, orderId, getNextMessageId(), "order", orderTotal));
    }

    // the compensation: the order was saved, the payment failed, so the order is rejected
    @Override
    @Transactional
    public void rejectOrder(final long orderId, final String reason) {
        LOGGER.warn("Rejecting the order {}: '{}'", orderId, reason);
        updateStatus(orderId, OrderStatus.PAYMENT_FAILED);
    }

    @Override
    @Transactional
    public void markProcessed(final long orderId) {
        updateStatus(orderId, OrderStatus.PROCESSED);
    }

    // ---- after the saga: the delivery is choreographed (restaurant -> delivery), the order only records it

    @Override
    @Transactional
    public void handleOrderDelivered(final OrderDeliveredEvent orderDeliveredEvent) {
        LOGGER.info("The order with the ID {} of the customer {} was successfully delivered!",
                orderDeliveredEvent.getOrderId(), orderDeliveredEvent.getCustomerId());
        updateStatus(orderDeliveredEvent.getOrderId(), OrderStatus.DELIVERED);
    }

    @Transactional
    public void handleCustomerUpdated(final CustomerUpdatedEvent customerUpdatedEvent) {
        LOGGER.info("Updating the orders for the customer with the ID {}...", customerUpdatedEvent.getCustomerId());

        // TODO insert magic here
    }

    @Transactional
    public void handleCustomerCreated(final CustomerCreatedEvent customerCreatedEvent) {
        final long customerId = customerCreatedEvent.getCustomerId();
        final String customerEmail = customerCreatedEvent.getCustomerEmail();
        LOGGER.info("New customer created with ID {} and email '{}' - order service is now aware of this customer",
                customerId, customerEmail);

        // demonstrates event-driven awareness; in a real system, we may cache the customer data or perform validations
        LOGGER.debug("Order service can now accept orders for customer {}", customerId);
    }

    // the saga starts after the commit: the other services must find the saved order
    private void startCreateOrderSaga(final long customerId, final long orderId, final double orderTotal) {
        runAfterCommit(() -> {
            publishOrderCreatedEvent(customerId, orderId);
            sagaEvents.publish(new OrderPlaced(orderId, customerId, orderTotal));
        });
    }

    private void updateStatus(final long orderId, final OrderStatus status) {
        final Optional<Order> orderOpt = persistenceOutboundPort.findById(orderId);
        if (orderOpt.isEmpty()) {
            LOGGER.warn("No order with the ID {}, so it cannot become {}. " +
                    "Skipping gracefully (possibly deleted, out-of-order, or stale message)", orderId, status);
            return;
        }

        final Order order = orderOpt.get();
        order.setStatus(status);
        persistenceOutboundPort.save(order);
        LOGGER.info("Order {} status updated to {}", orderId, status);
    }

    private static void runAfterCommit(final Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    private static OrderSummaryDTO toSummary(final Order order) {
        return new OrderSummaryDTO(order.getId(), order.getCustomerId(), order.getTotal(),
                String.valueOf(order.getStatus()), order.getCreationDate());
    }

    private void publishOrderCreatedEvent(final long customerId, final long orderId) {
        messagingOutboundPort.publishOrderCreatedEvent(
                new OrderCreatedEvent(getNextMessageId(), getNextEventId(), customerId, orderId));
    }

    private Order convertCommandIntoOrder(final CreateOrderCommand command) {
        return new Order(command.getCustomerId(), command.getOrderTotal());
    }

    private Order convertDTOIntoOrder(final OrderDTO orderDTO) {
        return new Order(orderDTO.customerId(), orderDTO.getOrderTotal());
    }

    private long saveOrder(final Order order) {
        sleepALittle();
        return persistenceOutboundPort.save(order);
    }

    private long getNextMessageId() {
        return MESSAGE_ID_COUNTER.incrementAndGet();
    }

    private long getNextEventId() {
        // returned from the saved database event, before sending it (using transactional messaging)
        return EVENT_ID_COUNTER.incrementAndGet();
    }

    // simulate a long running operation
    private void sleepALittle() {
        try {
            Thread.sleep(500);
        } catch (InterruptedException e) {
            LOGGER.error(e.getMessage(), e);
        }
    }
}
