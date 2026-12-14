package net.safedata.microservices.training.order.saga;

import net.safedata.microservices.training.message.event.order.OrderChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderNotChargedEvent;
import net.safedata.microservices.training.message.event.order.OrderProcessedEvent;
import org.axonframework.modelling.saga.EndSaga;
import org.axonframework.modelling.saga.SagaEventHandler;
import org.axonframework.modelling.saga.StartSaga;

/**
 * The createOrder saga, orchestrated (Axon Framework): one instance per order, found by its 'orderId'.
 *
 * <pre>
 *   OrderPlaced          -> charge the order                  (billing-service)
 *   OrderChargedEvent    -> approve it, send it to the kitchen (local, restaurant-service)
 *   OrderNotChargedEvent -> reject it: the compensation        (local)              -> the saga ends
 *   OrderProcessedEvent  -> mark it processed                  (local)              -> the saga ends
 * </pre>
 *
 * The delivery that follows is choreographed (restaurant-service -> delivery-service), outside the saga.
 */
public class CreateOrderSaga {

    private static final String ORDER_ID = "orderId";

    // injected by Axon each time the saga is loaded (SagaConfig); not part of the saga's state
    private transient CreateOrderSagaSteps steps;

    // the saga's state: what the later steps need
    private long customerId;
    private double orderTotal;

    public void setSteps(final CreateOrderSagaSteps steps) {
        this.steps = steps;
    }

    @StartSaga
    @SagaEventHandler(associationProperty = ORDER_ID)
    public void on(final OrderPlaced orderPlaced) {
        this.customerId = orderPlaced.customerId();
        this.orderTotal = orderPlaced.orderTotal();
        steps.chargeOrder(customerId, orderPlaced.orderId(), orderTotal);
    }

    @SagaEventHandler(associationProperty = ORDER_ID)
    public void on(final OrderChargedEvent orderCharged) {
        steps.approveOrder(orderCharged.getOrderId());
        steps.processOrder(customerId, orderCharged.getOrderId(), orderTotal);
    }

    @EndSaga
    @SagaEventHandler(associationProperty = ORDER_ID)
    public void on(final OrderNotChargedEvent orderNotCharged) {
        steps.rejectOrder(orderNotCharged.getOrderId(), orderNotCharged.getReason());
    }

    @EndSaga
    @SagaEventHandler(associationProperty = ORDER_ID)
    public void on(final OrderProcessedEvent orderProcessed) {
        steps.markProcessed(orderProcessed.getOrderId());
    }
}
