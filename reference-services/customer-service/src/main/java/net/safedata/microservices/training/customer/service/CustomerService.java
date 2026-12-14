package net.safedata.microservices.training.customer.service;

import net.safedata.microservices.training.customer.domain.model.Customer;
import net.safedata.microservices.training.customer.outbound.port.MessagingOutboundPort;
import net.safedata.microservices.training.customer.outbound.port.PersistenceOutboundPort;
import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.marker.port.InboundPort;
import net.safedata.microservices.training.message.event.customer.CustomerCreatedEvent;
import net.safedata.microservices.training.message.event.order.*;

import java.util.Optional;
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

    public Optional<CustomerDTO> getCustomer(long customerId) {
        return persistenceOutboundPort.findById(customerId)
                                      .map(customer -> new CustomerDTO(customer.getName(), customer.getEmail()));
    }

    public void handleOrderCharged(OrderChargedEvent event) {
        // the createOrder saga of order-service sends the paid order to the restaurant (ProcessOrderCommand)
        LOGGER.info("Order {} charged for customer {}", event.getOrderId(), event.getCustomerId());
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
