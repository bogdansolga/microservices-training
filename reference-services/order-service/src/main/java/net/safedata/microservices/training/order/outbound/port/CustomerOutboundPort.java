package net.safedata.microservices.training.order.outbound.port;

import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.marker.port.OutboundPort;

import java.util.concurrent.CompletableFuture;

public interface CustomerOutboundPort extends OutboundPort {
    // completes with null when customer-service is unavailable (the fallback)
    CompletableFuture<CustomerDTO> getCustomer(long customerId);
}
