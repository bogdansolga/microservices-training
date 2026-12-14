package net.safedata.microservices.training.order.service;

import net.safedata.microservices.training.message.event.order.OrderChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderDeliveredEvent;
import net.safedata.microservices.training.message.event.order.OrderNotChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderProcessedEvent;
import net.safedata.microservices.training.order.domain.model.Order;
import net.safedata.microservices.training.order.domain.model.OrderStatus;
import net.safedata.microservices.training.order.outbound.port.MessagingOutboundPort;
import net.safedata.microservices.training.order.outbound.port.PersistenceOutboundPort;
import org.axonframework.eventhandling.gateway.EventGateway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * The replies of the other services go to the createOrder saga; the saga's steps update the order, and skip an
 * order that does not exist (deleted, out-of-order or stale message).
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceEventHandlerTest {

    @Mock
    private MessagingOutboundPort messagingOutboundPort;

    @Mock
    private PersistenceOutboundPort persistenceOutboundPort;

    @Mock
    private EventGateway sagaEvents;

    @Mock
    private OrderComposer orderComposer;

    @InjectMocks
    private OrderService orderService;

    @Test
    void handleOrderCharged_shouldPassTheEventToTheSaga() {
        OrderChargedEvent event = new OrderChargedEvent(1L, 1L, 1L, 1L);

        orderService.handleOrderCharged(event);

        verify(sagaEvents).publish(event);
        verifyNoInteractions(persistenceOutboundPort);
    }

    @Test
    void handleOrderNotCharged_shouldPassTheEventToTheSaga() {
        OrderNotChargedEvent event = new OrderNotChargedEvent(1L, 1L, 1L, 1L, "Insufficient funds");

        orderService.handleOrderNotCharged(event);

        verify(sagaEvents).publish(event);
    }

    @Test
    void handleOrderProcessed_shouldPassTheEventToTheSaga() {
        OrderProcessedEvent event = new OrderProcessedEvent(1L, 1L, 1L, 1L);

        orderService.handleOrderProcessed(event);

        verify(sagaEvents).publish(event);
    }

    @Test
    void approveOrder_shouldHandleGracefully_whenOrderDoesNotExist() {
        long nonExistentOrderId = 999L;
        when(persistenceOutboundPort.findById(nonExistentOrderId)).thenReturn(Optional.empty());

        orderService.approveOrder(nonExistentOrderId);

        verify(persistenceOutboundPort).findById(nonExistentOrderId);
        verify(persistenceOutboundPort, never()).save(any(Order.class));
    }

    @Test
    void approveOrder_shouldUpdateOrderStatus_whenOrderExists() {
        long orderId = 1L;
        Order order = new Order(1L, 100.0);
        order.setStatus(OrderStatus.CREATED);
        when(persistenceOutboundPort.findById(orderId)).thenReturn(Optional.of(order));

        orderService.approveOrder(orderId);

        verify(persistenceOutboundPort).save(order);
        assertEquals(OrderStatus.PAYED, order.getStatus());
    }

    @Test
    void rejectOrder_shouldSetPaymentFailed_whenOrderExists() {
        long orderId = 1L;
        Order order = new Order(1L, 100.0);
        when(persistenceOutboundPort.findById(orderId)).thenReturn(Optional.of(order));

        orderService.rejectOrder(orderId, "Insufficient funds");

        verify(persistenceOutboundPort).save(order);
        assertEquals(OrderStatus.PAYMENT_FAILED, order.getStatus());
    }

    @Test
    void rejectOrder_shouldHandleGracefully_whenOrderDoesNotExist() {
        long nonExistentOrderId = 999L;
        when(persistenceOutboundPort.findById(nonExistentOrderId)).thenReturn(Optional.empty());

        orderService.rejectOrder(nonExistentOrderId, "Insufficient funds");

        verify(persistenceOutboundPort, never()).save(any(Order.class));
    }

    @Test
    void markProcessed_shouldHandleGracefully_whenOrderDoesNotExist() {
        long nonExistentOrderId = 999L;
        when(persistenceOutboundPort.findById(nonExistentOrderId)).thenReturn(Optional.empty());

        orderService.markProcessed(nonExistentOrderId);

        verify(persistenceOutboundPort, never()).save(any(Order.class));
    }

    @Test
    void handleOrderDelivered_shouldHandleGracefully_whenOrderDoesNotExist() {
        long nonExistentOrderId = 999L;
        OrderDeliveredEvent event = new OrderDeliveredEvent(1L, 1L, 1L, nonExistentOrderId);
        when(persistenceOutboundPort.findById(nonExistentOrderId)).thenReturn(Optional.empty());

        orderService.handleOrderDelivered(event);

        verify(persistenceOutboundPort).findById(nonExistentOrderId);
        verify(persistenceOutboundPort, never()).save(any(Order.class));
    }
}
