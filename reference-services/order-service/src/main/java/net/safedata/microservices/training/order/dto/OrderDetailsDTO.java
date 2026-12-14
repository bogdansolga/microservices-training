package net.safedata.microservices.training.order.dto;

import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.dto.order.PaymentDTO;

import java.io.Serializable;
import java.util.List;

/**
 * readOrder, composed: the order (order-service), its customer (customer-service) and its payments
 * (billing-service); 'unavailable' names the services that did not answer in time, whose part is empty
 */
public record OrderDetailsDTO(OrderSummaryDTO order, CustomerDTO customer, List<PaymentDTO> payments,
                              List<String> unavailable) implements Serializable {}
