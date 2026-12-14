package net.safedata.microservices.training.order.service;

import net.safedata.microservices.training.dto.customer.CustomerDTO;
import net.safedata.microservices.training.dto.order.PaymentDTO;
import net.safedata.microservices.training.order.dto.OrderDetailsDTO;
import net.safedata.microservices.training.order.dto.OrderSummaryDTO;
import net.safedata.microservices.training.order.outbound.port.BillingOutboundPort;
import net.safedata.microservices.training.order.outbound.port.CustomerOutboundPort;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

// the composition only; the resilience of each call: RemoteCallsResilienceTest
class OrderComposerTest {

    private static final OrderSummaryDTO ORDER = new OrderSummaryDTO(7, 3, 42.5, "PAYED", LocalDateTime.now());
    private static final CustomerDTO CUSTOMER = new CustomerDTO("Maria", "maria@epiceats.local");
    private static final PaymentDTO PAYMENT_7 =
            new PaymentDTO(1L, 3L, 7L, BigDecimal.valueOf(42.5), "PAID", LocalDateTime.now());
    private static final PaymentDTO PAYMENT_8 =
            new PaymentDTO(2L, 3L, 8L, BigDecimal.TEN, "PAID", LocalDateTime.now());

    private final CustomerOutboundPort customers = mock(CustomerOutboundPort.class);
    private final BillingOutboundPort billing = mock(BillingOutboundPort.class);
    private final OrderComposer composer = new OrderComposer(customers, billing);

    @Test
    void composesTheOrderWithItsCustomerAndOnlyItsPayments() {
        when(customers.getCustomer(3)).thenReturn(completedFuture(CUSTOMER));
        when(billing.getPayments(3)).thenReturn(completedFuture(List.of(PAYMENT_7, PAYMENT_8)));

        OrderDetailsDTO details = composer.compose(ORDER).join();

        assertEquals(ORDER, details.order());
        assertEquals(CUSTOMER, details.customer());
        assertEquals(List.of(PAYMENT_7), details.payments());
        assertTrue(details.unavailable().isEmpty());
    }

    @Test
    void anUnavailableService_givesAPartialOrder() {
        when(customers.getCustomer(3)).thenReturn(completedFuture(CUSTOMER));
        when(billing.getPayments(3)).thenReturn(completedFuture(null));

        OrderDetailsDTO details = composer.compose(ORDER).join();

        assertEquals(CUSTOMER, details.customer());
        assertEquals(List.of(), details.payments());
        assertEquals(List.of("billing-service"), details.unavailable());
    }

    @Test
    void bothServicesUnavailable_givesTheOrderAlone() {
        when(customers.getCustomer(3)).thenReturn(completedFuture(null));
        when(billing.getPayments(3)).thenReturn(completedFuture(null));

        OrderDetailsDTO details = composer.compose(ORDER).join();

        assertEquals(ORDER, details.order());
        assertNull(details.customer());
        assertEquals(List.of("customer-service", "billing-service"), details.unavailable());
    }
}
