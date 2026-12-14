package net.safedata.microservices.training.order.service;

public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(final long orderId) {
        super("There is no order with the ID " + orderId);
    }
}
