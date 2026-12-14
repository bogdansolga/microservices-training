package net.safedata.microservices.training.order.outbound.adapter;

import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.marker.adapter.OutboundAdapter;
import net.safedata.microservices.training.order.outbound.port.CustomerOutboundPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.concurrent.CompletableFuture;

/**
 * GET customer-service /customer/{customerId}, guarded by Resilience4j. The aspects run in their default order,
 * outermost first: Retry ( CircuitBreaker ( RateLimiter ( TimeLimiter ( Bulkhead ( the call ) ) ) ) ).
 * The thread-pool bulkhead runs the call on its own pool; the time limiter bounds each attempt; the rate limiter caps
 * our calls; the breaker counts each attempt; retry repeats the whole stack. The only fallback is on the outermost
 * {@code @Retry}: a fallback on an inner aspect would turn the failure into a result, and nothing would be retried.
 * The settings: {@code resilience4j.*.instances.customerService} in application.yml.
 */
@Component
public class CustomerRestOutboundAdapter implements CustomerOutboundPort, OutboundAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger(CustomerRestOutboundAdapter.class);

    private static final String CUSTOMER_SERVICE = "customerService";

    private final RestClient customerClient;

    public CustomerRestOutboundAdapter(@Qualifier("customerClient") final RestClient customerClient) {
        this.customerClient = customerClient;
    }

    @Override
    @Retry(name = CUSTOMER_SERVICE, fallbackMethod = "customerUnavailable")
    @CircuitBreaker(name = CUSTOMER_SERVICE)
    @RateLimiter(name = CUSTOMER_SERVICE)
    @TimeLimiter(name = CUSTOMER_SERVICE)
    @Bulkhead(name = CUSTOMER_SERVICE, type = Bulkhead.Type.THREADPOOL)
    public CompletableFuture<CustomerDTO> getCustomer(final long customerId) {
        return CompletableFuture.completedFuture(customerClient.get()
                                                              .uri("/customer/{customerId}", customerId)
                                                              .retrieve()
                                                              .body(CustomerDTO.class));
    }

    // the fallback, after the retries: the order is returned without its customer
    private CompletableFuture<CustomerDTO> customerUnavailable(final long customerId, final Throwable cause) {
        LOGGER.warn("customer-service is unavailable, the order is returned without its customer: {}",
                cause.toString());
        return CompletableFuture.completedFuture(null);
    }
}
