package net.safedata.microservices.training.order.outbound.adapter;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.springboot.bulkhead.autoconfigure.BulkheadAutoConfiguration;
import io.github.resilience4j.springboot.circuitbreaker.autoconfigure.CircuitBreakerAutoConfiguration;
import io.github.resilience4j.springboot.ratelimiter.autoconfigure.RateLimiterAutoConfiguration;
import io.github.resilience4j.springboot.retry.autoconfigure.RetryAutoConfiguration;
import io.github.resilience4j.springboot.scheduled.threadpool.autoconfigure.ContextAwareScheduledThreadPoolAutoConfiguration;
import io.github.resilience4j.springboot.timelimiter.autoconfigure.TimeLimiterAutoConfiguration;
import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.dto.order.PaymentDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/**
 * The two adapters behind the Resilience4j aspects (a slim context: the adapters, mock HTTP servers, the aspects'
 * auto-configuration; application.yml's settings, a shorter time limiter and breaker window).
 */
@SpringBootTest(classes = {CustomerRestOutboundAdapter.class, BillingRestOutboundAdapter.class,
                           RemoteCallsResilienceTest.MockServices.class},
                properties = {"resilience4j.timelimiter.configs.default.timeout-duration=300ms",
                              "resilience4j.retry.configs.default.wait-duration=10ms",
                              "resilience4j.circuitbreaker.configs.default.sliding-window-size=4",
                              "resilience4j.circuitbreaker.configs.default.minimum-number-of-calls=4"})
@ImportAutoConfiguration({AopAutoConfiguration.class, RetryAutoConfiguration.class,
                          CircuitBreakerAutoConfiguration.class, RateLimiterAutoConfiguration.class,
                          TimeLimiterAutoConfiguration.class, BulkheadAutoConfiguration.class,
                          ContextAwareScheduledThreadPoolAutoConfiguration.class})
class RemoteCallsResilienceTest {

    private static final String CUSTOMER_3 = "http://customer-service/customer/3";
    private static final String MARIA = "{\"name\": \"Maria\", \"email\": \"maria@epiceats.local\"}";

    @Configuration
    static class MockServices {
        private final RestClient.Builder customer = RestClient.builder().baseUrl("http://customer-service");
        private final RestClient.Builder billing = RestClient.builder().baseUrl("http://billing-service");
        private final MockRestServiceServer customerServer = MockRestServiceServer.bindTo(customer).build();
        private final MockRestServiceServer billingServer = MockRestServiceServer.bindTo(billing).build();

        @Bean RestClient customerClient() { return customer.build(); }
        @Bean RestClient billingClient() { return billing.build(); }
        @Bean MockRestServiceServer customerServer() { return customerServer; }
        @Bean MockRestServiceServer billingServer() { return billingServer; }
    }

    @Autowired private CustomerRestOutboundAdapter customers;
    @Autowired private BillingRestOutboundAdapter billing;
    @Autowired @Qualifier("customerServer") private MockRestServiceServer customerServer;
    @Autowired @Qualifier("billingServer") private MockRestServiceServer billingServer;
    @Autowired private CircuitBreakerRegistry breakers;

    @BeforeEach
    void reset() {
        customerServer.reset();
        billingServer.reset();
        breakers.getAllCircuitBreakers().forEach(CircuitBreaker::reset);
    }

    @Test
    void anAnswer_goesThroughTheAspects() {
        customerServer.expect(once(), requestTo(CUSTOMER_3)).andRespond(withSuccess(MARIA, MediaType.APPLICATION_JSON));

        assertEquals(new CustomerDTO("Maria", "maria@epiceats.local"), customers.getCustomer(3).join());
        customerServer.verify();
    }

    @Test
    void aServerError_isRetriedThenFallsBack() {
        customerServer.expect(times(2), requestTo(CUSTOMER_3)).andRespond(withServiceUnavailable());

        assertNull(customers.getCustomer(3).join());
        customerServer.verify();
    }

    @Test
    void aNotFound_isNotRetriedNorCountedByTheBreaker() {
        customerServer.expect(once(), requestTo(CUSTOMER_3)).andRespond(withResourceNotFound());

        assertNull(customers.getCustomer(3).join());
        customerServer.verify();
        assertEquals(0, breakers.circuitBreaker("customerService").getMetrics().getNumberOfFailedCalls());
    }

    @Test
    void theBreakerOpens_andTheNextCallGoesStraightToTheFallback() {
        // two calls of two attempts: four failures, the window is full and the failure rate 100%
        customerServer.expect(times(4), requestTo(CUSTOMER_3)).andRespond(withServiceUnavailable());
        assertNull(customers.getCustomer(3).join());
        assertNull(customers.getCustomer(3).join());

        CircuitBreaker breaker = breakers.circuitBreaker("customerService");
        assertEquals(CircuitBreaker.State.OPEN, breaker.getState());

        // no request reaches the server (verify would report it) and the open breaker is not retried
        assertNull(customers.getCustomer(3).join());
        customerServer.verify();
        assertEquals(1, breaker.getMetrics().getNumberOfNotPermittedCalls());
    }

    @Test
    void aSlowAnswer_isCutByTheTimeLimiter() {
        customerServer.expect(manyTimes(), requestTo(CUSTOMER_3)).andRespond(request -> {
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return withSuccess(MARIA, MediaType.APPLICATION_JSON).createResponse(request);
        });

        long start = System.nanoTime();
        assertNull(customers.getCustomer(3).join());
        long millis = (System.nanoTime() - start) / 1_000_000;

        // two attempts of 300 ms and a 10 ms wait
        assertTrue(millis < 1_500, "the call waited " + millis + " ms");
    }

    @Test
    void eachServiceHasItsOwnBreaker() {
        customerServer.expect(times(4), requestTo(CUSTOMER_3)).andRespond(withServiceUnavailable());
        customers.getCustomer(3).join();
        customers.getCustomer(3).join();
        billingServer.expect(once(), requestTo("http://billing-service/billing/3")).andRespond(withSuccess("[]",
                MediaType.APPLICATION_JSON));

        assertEquals(CircuitBreaker.State.OPEN, breakers.circuitBreaker("customerService").getState());
        assertEquals(List.<PaymentDTO>of(), billing.getPayments(3).join());
        billingServer.verify();
    }
}
