package net.safedata.microservices.training.order.saga;

/**
 * What the createOrder saga asks the order service to do: a command to another service, or a local transaction.
 * The saga decides the order of the steps; the order service ({@code OrderService}) carries them out.
 */
public interface CreateOrderSagaSteps {

    // ChargeOrderCommand -> billing-service
    void chargeOrder(long customerId, long orderId, double orderTotal);

    // local: the order is PAYED
    void approveOrder(long orderId);

    // ProcessOrderCommand -> restaurant-service
    void processOrder(long customerId, long orderId, double orderTotal);

    // local, the compensation: the order is PAYMENT_FAILED
    void rejectOrder(long orderId, String reason);

    // local: the order is PROCESSED
    void markProcessed(long orderId);
}
