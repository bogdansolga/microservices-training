package net.safedata.microservices.training.order.inbound.adapter;

import java.util.concurrent.CompletableFuture;
import net.safedata.microservices.training.dto.order.OrderDTO;
import net.safedata.microservices.training.marker.adapter.InboundAdapter;
import net.safedata.microservices.training.order.dto.OrderDetailsDTO;
import net.safedata.microservices.training.order.dto.OrderSummaryDTO;
import net.safedata.microservices.training.order.inbound.port.RestInboundPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/order")
public class OrderController implements InboundAdapter {

    private final RestInboundPort restInboundPort;

    @Autowired
    public OrderController(final RestInboundPort restInboundPort) {
        this.restInboundPort = restInboundPort;
    }

    @PostMapping
    public ResponseEntity<String> createOrder(@RequestBody final OrderDTO orderDTO) {
        restInboundPort.createOrder(orderDTO);

        return ResponseEntity.ok("The order was successfully created");
    }

    // the newest orders first
    @GetMapping
    public List<OrderSummaryDTO> getOrders(@RequestParam(defaultValue = "50") final int limit) {
        if (limit < 1 || limit > 500) {
            throw new IllegalArgumentException("The limit must be between 1 and 500");
        }
        return restInboundPort.getLatestOrders(limit);
    }

    // readOrder: the order, its customer and its payments (an API composition)
    @GetMapping("/{orderId}")
    public CompletableFuture<OrderDetailsDTO> getOrder(@PathVariable final long orderId) {
        return restInboundPort.getOrder(orderId);
    }
}
