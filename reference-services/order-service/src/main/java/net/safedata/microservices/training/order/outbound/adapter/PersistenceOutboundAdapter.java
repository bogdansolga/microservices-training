package net.safedata.microservices.training.order.outbound.adapter;

import net.safedata.microservices.training.marker.adapter.OutboundAdapter;
import net.safedata.microservices.training.order.domain.model.Order;
import net.safedata.microservices.training.order.domain.repository.OrderRepository;
import net.safedata.microservices.training.order.outbound.port.PersistenceOutboundPort;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Service
public class PersistenceOutboundAdapter implements PersistenceOutboundPort, OutboundAdapter {

    private final OrderRepository orderRepository;

    @Autowired
    public PersistenceOutboundAdapter(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    @Override
    @Transactional(
            readOnly = false,
            propagation = Propagation.REQUIRED,
            isolation = Isolation.READ_COMMITTED
    )
    public long save(Order order) {
        return orderRepository.save(order)
                              .getId();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Order> findById(long orderId) {
        return orderRepository.findById(orderId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Order> findLatest(int limit) {
        return orderRepository.findAllByOrderByIdDesc(Limit.of(limit));
    }
}
