package net.safedata.microservices.training.customer.service;

import net.safedata.microservices.training.customer.domain.model.Customer;
import net.safedata.microservices.training.customer.outbound.port.MessagingOutboundPort;
import net.safedata.microservices.training.customer.outbound.port.PersistenceOutboundPort;
import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.marker.port.InboundPort;
import net.safedata.microservices.training.message.command.order.ProcessOrderCommand;
import net.safedata.microservices.training.message.event.customer.CustomerCreatedEvent;
import net.safedata.microservices.training.message.event.order.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicLong;

@Service
public class CustomerService implements InboundPort {

    private static final Logger LOGGER = LoggerFactory.getLogger(CustomerService.class);

    // Sequential ID generators for realistic ID generation
    private static final AtomicLong MESSAGE_ID_COUNTER = new AtomicLong(2000);
    private static final AtomicLong EVENT_ID_COUNTER = new AtomicLong(6000);

    private final MessagingOutboundPort messagingOutboundPort;
    private final PersistenceOutboundPort persistenceOutboundPort;

    @Autowired
    public CustomerService(MessagingOutboundPort messagingOutboundPort,
                          PersistenceOutboundPort persistenceOutboundPort) {
        this.messagingOutboundPort = messagingOutboundPort;
        this.persistenceOutboundPort = persistenceOutboundPort;
    }

    public void createCustomer(CustomerDTO customerDTO) {
        LOGGER.info("Creating customer: {}", customerDTO.name());

        // Create and persist customer entity
        Customer customer = new Customer(
            customerDTO.name(),
            customerDTO.email(),
            null  // address not in DTO
        );
        long customerId = persistenceOutboundPort.save(customer);

        LOGGER.info("Customer persisted with id: {}", customerId);

        // Publish customer created event
        messagingOutboundPort.publishCustomerCreatedEvent(
            new CustomerCreatedEvent(getNextMessageId(), getNextEventId(), customerId, customerDTO.email()));
    }

    public void handleOrderCreated(OrderCreatedEvent event) {
        LOGGER.info("Handling OrderCreatedEvent for customer: {}", event.getCustomerId());
    }

    public void handleOrderCharged(OrderChargedEvent event) {
        LOGGER.info("Order {} charged for customer {}", event.getOrderId(), event.getCustomerId());

        // only a paid order is sent to the restaurant
        messagingOutboundPort.publishProcessOrderCommand(
            new ProcessOrderCommand(event.getCustomerId(), event.getOrderId(), getNextMessageId(), "order", 100.0));
    }

    public void handleOrderNotCharged(OrderNotChargedEvent event) {
        LOGGER.info("Order {} not charged for customer {}", event.getOrderId(), event.getCustomerId());
    }

    public void handleOrderProcessed(OrderProcessedEvent event) {
        LOGGER.info("Order {} processed", event.getOrderId());
    }

    public void handleOrderDelivered(OrderDeliveredEvent event) {
        LOGGER.info("Order {} delivered", event.getOrderId());
    }

    private long getNextMessageId() {
        return MESSAGE_ID_COUNTER.incrementAndGet();
    }

    private long getNextEventId() {
        return EVENT_ID_COUNTER.incrementAndGet();
    }
}
