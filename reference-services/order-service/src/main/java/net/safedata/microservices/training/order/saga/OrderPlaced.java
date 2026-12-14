package net.safedata.microservices.training.order.saga;

// a local event (never on Kafka): the order is saved, its saga starts
public record OrderPlaced(long orderId, long customerId, double orderTotal) {}
