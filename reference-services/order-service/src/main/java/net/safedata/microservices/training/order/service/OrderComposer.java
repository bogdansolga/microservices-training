package net.safedata.microservices.training.order.service;

import net.safedata.microservices.training.dto.order.PaymentDTO;
import net.safedata.microservices.training.order.dto.OrderDetailsDTO;
import net.safedata.microservices.training.order.dto.OrderSummaryDTO;
import net.safedata.microservices.training.order.outbound.port.BillingOutboundPort;
import net.safedata.microservices.training.order.outbound.port.CustomerOutboundPort;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * The API composer of readOrder: it calls the customer and billing services in parallel and combines the answers.
 * The resilience (bulkheads, timeouts, retries, breakers, fallbacks) lives on the outbound adapters, as Resilience4j
 * annotations. A service that is down or slow completes with null (its fallback): its part stays empty and the
 * service is named in 'unavailable', so the client gets a partial order instead of an error.
 */
@Component
public class OrderComposer {

    private final CustomerOutboundPort customerOutboundPort;
    private final BillingOutboundPort billingOutboundPort;

    public OrderComposer(final CustomerOutboundPort customerOutboundPort,
                         final BillingOutboundPort billingOutboundPort) {
        this.customerOutboundPort = customerOutboundPort;
        this.billingOutboundPort = billingOutboundPort;
    }

    public CompletableFuture<OrderDetailsDTO> compose(final OrderSummaryDTO order) {
        final long customerId = order.customerId();

        // both calls start here, before they are combined
        return customerOutboundPort.getCustomer(customerId)
                .thenCombine(billingOutboundPort.getPayments(customerId), (c, p) -> {
                    final List<String> unavailable = new ArrayList<>();
                    if (c == null) unavailable.add("customer-service");
                    if (p == null) unavailable.add("billing-service");
                    final List<PaymentDTO> orderPayments = p == null ? List.of() : p.stream()
                            .filter(payment -> Objects.equals(payment.orderId(), order.orderId()))
                            .toList();
                    return new OrderDetailsDTO(order, c, orderPayments, unavailable);
                });
    }
}
