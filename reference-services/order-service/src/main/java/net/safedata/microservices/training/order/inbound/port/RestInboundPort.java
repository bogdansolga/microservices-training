package net.safedata.microservices.training.order.inbound.port;

import java.util.concurrent.CompletableFuture;
import net.safedata.microservices.training.dto.order.OrderDTO;
import net.safedata.microservices.training.marker.port.InboundPort;
import net.safedata.microservices.training.order.dto.OrderDetailsDTO;
import net.safedata.microservices.training.order.dto.OrderSummaryDTO;

import java.util.List;

public interface RestInboundPort extends InboundPort {

    void createOrder(final OrderDTO orderDTO);

    List<OrderSummaryDTO> getLatestOrders(final int limit);

    CompletableFuture<OrderDetailsDTO> getOrder(long orderId);
}
