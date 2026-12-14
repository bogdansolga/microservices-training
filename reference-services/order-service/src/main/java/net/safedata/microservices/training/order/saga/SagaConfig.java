package net.safedata.microservices.training.order.saga;

import org.axonframework.config.Configuration;
import org.axonframework.config.DefaultConfigurer;
import org.axonframework.eventhandling.gateway.EventGateway;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;

import java.util.function.Supplier;

/**
 * Axon Framework, the minimum for a saga: an in-process event bus, a subscribing processor (the saga runs in the
 * caller's thread and transaction) and an in-memory saga store. No Axon Server, no event store; the Axon Spring Boot
 * starter is not used (it targets Spring Boot 3), so the configuration is built here with Axon's own Configurer.
 * In-memory: a restart loses the running sagas; a persistent store (JPA, JDBC) keeps them.
 */
@org.springframework.context.annotation.Configuration
public class SagaConfig {

    @Bean(destroyMethod = "shutdown")
    public Configuration axonConfiguration(final ObjectProvider<CreateOrderSagaSteps> steps) {
        return start(steps::getObject);    // lazy: the steps (OrderService) need the EventGateway below
    }

    @Bean
    public EventGateway sagaEventGateway(final Configuration axonConfiguration) {
        return axonConfiguration.eventGateway();
    }

    public static Configuration start(final Supplier<CreateOrderSagaSteps> steps) {
        final Configuration configuration =
                DefaultConfigurer.defaultConfiguration()
                                 .configureResourceInjector(config -> saga -> {
                                     if (saga instanceof CreateOrderSaga createOrderSaga) {
                                         createOrderSaga.setSteps(steps.get());
                                     }
                                 })
                                 .eventProcessing(processing -> processing.usingSubscribingEventProcessors()
                                                                          .registerSaga(CreateOrderSaga.class))
                                 .buildConfiguration();
        configuration.start();
        return configuration;
    }
}
