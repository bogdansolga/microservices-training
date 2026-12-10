package net.safedata.microservices.training.order;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// in-memory H2, so the test does not lock the '~/orders' file used by a running order-service
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:orders-test;DB_CLOSE_DELAY=-1")
public class OrderServiceApplicationTests {

	@Test
	public void contextLoads() {
	}
}
