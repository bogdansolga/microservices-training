package net.safedata.microservices.training.order.outbound.adapter;

import io.github.resilience4j.bulkhead.annotation.Bulkhead;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import net.safedata.microservices.training.dto.order.PaymentDTO;
import net.safedata.microservices.training.marker.adapter.OutboundAdapter;
import net.safedata.microservices.training.order.outbound.port.BillingOutboundPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * GET billing-service /billing/{customerId}: the customer's payments; the composer keeps the order's.
 * Guarded like {@link CustomerRestOutboundAdapter} (the order of the aspects, the one fallback on {@code @Retry}),
 * with its own instances: {@code resilience4j.*.instances.billingService}, so a slow billing-service cannot take
 * the threads or open the breaker of the customer calls.
 */
@Component
public class BillingRestOutboundAdapter implements BillingOutboundPort, OutboundAdapter {

    private static final Logger LOGGER = LoggerFactory.getLogger(BillingRestOutboundAdapter.class);

    private static final String BILLING_SERVICE = "billingService";

    private static final ParameterizedTypeReference<List<PaymentDTO>> PAYMENTS = new ParameterizedTypeReference<>() {};

    private final RestClient billingClient;

    public BillingRestOutboundAdapter(@Qualifier("billingClient") final RestClient billingClient) {
        this.billingClient = billingClient;
    }

    @Override
    @Retry(name = BILLING_SERVICE, fallbackMethod = "paymentsUnavailable")
    @CircuitBreaker(name = BILLING_SERVICE)
    @RateLimiter(name = BILLING_SERVICE)
    @TimeLimiter(name = BILLING_SERVICE)
    @Bulkhead(name = BILLING_SERVICE, type = Bulkhead.Type.THREADPOOL)
    public CompletableFuture<List<PaymentDTO>> getPayments(final long customerId) {
        return CompletableFuture.completedFuture(billingClient.get()
                                                             .uri("/billing/{customerId}", customerId)
                                                             .retrieve()
                                                             .body(PAYMENTS));
    }

    // the fallback, after the retries: the order is returned without its payments
    private CompletableFuture<List<PaymentDTO>> paymentsUnavailable(final long customerId, final Throwable cause) {
        LOGGER.warn("billing-service is unavailable, the order is returned without its payments: {}",
                cause.toString());
        return CompletableFuture.completedFuture(null);
    }
}
