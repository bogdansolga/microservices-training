package net.safedata.microservices.training.order.dto;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * The summary of an order, as returned by the REST API
 */
public record OrderSummaryDTO(long orderId, long customerId, double total, String status,
                              LocalDateTime creationDate) implements Serializable {}
