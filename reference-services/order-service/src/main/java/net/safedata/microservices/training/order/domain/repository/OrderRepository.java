package net.safedata.microservices.training.order.domain.repository;

import net.safedata.microservices.training.order.domain.model.Order;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderRepository extends CrudRepository<Order, Long> {

    // the newest orders first
    List<Order> findAllByOrderByIdDesc(Limit limit);
}
