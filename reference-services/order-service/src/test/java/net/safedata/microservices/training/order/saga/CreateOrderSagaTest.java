package net.safedata.microservices.training.order.saga;

import net.safedata.microservices.training.message.event.order.OrderChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderNotChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderProcessedEvent;
import org.axonframework.config.Configuration;
import org.axonframework.eventhandling.gateway.EventGateway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.*;

// the saga in the real Axon configuration (SagaConfig), its steps mocked
class CreateOrderSagaTest {

    private final CreateOrderSagaSteps steps = mock(CreateOrderSagaSteps.class);

    private Configuration axon;
    private EventGateway events;

    @BeforeEach
    void startAxon() {
        axon = SagaConfig.start(() -> steps);
        events = axon.eventGateway();
    }

    @AfterEach
    void stopAxon() {
        axon.shutdown();
    }

    @Test
    void happyPath_chargesApprovesSendsToTheKitchenThenEnds() {
        events.publish(new OrderPlaced(7, 3, 42.5));
        verify(steps).chargeOrder(3, 7, 42.5);

        events.publish(new OrderChargedEvent(1, 1, 3, 7));
        verify(steps).approveOrder(7);
        verify(steps).processOrder(3, 7, 42.5);

        events.publish(new OrderProcessedEvent(1, 1, 3, 7));
        verify(steps).markProcessed(7);

        // the saga has ended: a late duplicate changes nothing
        events.publish(new OrderProcessedEvent(1, 1, 3, 7));
        verify(steps, times(1)).markProcessed(7);
    }

    @Test
    void paymentFails_rejectsTheOrderAndEnds() {
        events.publish(new OrderPlaced(8, 3, 10.0));

        events.publish(new OrderNotChargedEvent(1, 1, 3, 8, "Insufficient funds"));
        verify(steps).rejectOrder(8, "Insufficient funds");
        verify(steps, never()).processOrder(anyLong(), anyLong(), anyDouble());

        // ended: a charge that arrives after the rejection is ignored
        events.publish(new OrderChargedEvent(1, 1, 3, 8));
        verify(steps, never()).approveOrder(8);
    }

    @Test
    void eachOrderHasItsOwnSaga() {
        events.publish(new OrderPlaced(1, 10, 5.0));
        events.publish(new OrderPlaced(2, 20, 6.0));

        events.publish(new OrderChargedEvent(1, 1, 20, 2));

        verify(steps).processOrder(20, 2, 6.0);
        verify(steps, never()).approveOrder(1);
    }

    @Test
    void anEventWithoutASaga_isIgnored() {
        events.publish(new OrderChargedEvent(1, 1, 3, 99));

        verifyNoInteractions(steps);
    }
}
