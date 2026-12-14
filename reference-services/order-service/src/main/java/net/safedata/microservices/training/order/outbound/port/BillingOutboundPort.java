package net.safedata.microservices.training.order.outbound.port;

import net.safedata.microservices.training.dto.order.PaymentDTO;
import net.safedata.microservices.training.marker.port.OutboundPort;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface BillingOutboundPort extends OutboundPort {
    // completes with null when billing-service is unavailable (the fallback)
    CompletableFuture<List<PaymentDTO>> getPayments(long customerId);
}
