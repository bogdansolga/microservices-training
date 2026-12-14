package net.safedata.microservices.training.message.command.order;

import net.safedata.microservices.training.marker.message.Channel;
import net.safedata.microservices.training.marker.message.MessageDetails;
import net.safedata.microservices.training.marker.message.Service;
import net.safedata.microservices.training.message.AbstractCommand;

import java.util.Objects;

@MessageDetails(
        publisher = Service.ORDER_SERVICE,     // the createOrder saga
        subscribers = Service.RESTAURANT_SERVICE,
        channel = Channel.PROCESS_ORDER
)
public class ProcessOrderCommand extends AbstractCommand {

    private static final String NAME = "ProcessOrder";

    private final String productName;
    private final double orderTotal;
    private final long customerId;
    private final long orderId;

    public ProcessOrderCommand(final long customerId, final long orderId, final long messageId,
                               final String productName, final double orderTotal) {
        super(messageId);
        this.customerId = customerId;
        this.orderId = orderId;
        this.productName = productName;
        this.orderTotal = orderTotal;
    }

    public long getCustomerId() {
        return customerId;
    }

    public long getOrderId() {
        return orderId;
    }

    public String getProductName() {
        return productName;
    }

    public double getOrderTotal() {
        return orderTotal;
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ProcessOrderCommand that = (ProcessOrderCommand) o;
        return Double.compare(that.orderTotal, orderTotal) == 0 &&
                customerId == that.customerId &&
                orderId == that.orderId &&
                Objects.equals(productName, that.productName);
    }

    @Override
    public int hashCode() {
        return Objects.hash(productName, orderTotal, customerId, orderId);
    }

}
