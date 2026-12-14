package net.safedata.microservices.training.order.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

// the HTTP clients of the readOrder composition: one per service, each with connect and read timeouts
@Configuration
public class RemoteServicesConfig {

    @Bean
    public RestClient customerClient(@Value("${services.customer.url:http://localhost:8083}") final String url,
                                     @Value("${services.timeout-ms:2000}") final long timeoutMillis) {
        return client(url, timeoutMillis);
    }

    @Bean
    public RestClient billingClient(@Value("${services.billing.url:http://localhost:8082}") final String url,
                                    @Value("${services.timeout-ms:2000}") final long timeoutMillis) {
        return client(url, timeoutMillis);
    }

    private static RestClient client(final String url, final long timeoutMillis) {
        final SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMillis));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMillis));
        return RestClient.builder().baseUrl(url).requestFactory(requestFactory).build();
    }
}
