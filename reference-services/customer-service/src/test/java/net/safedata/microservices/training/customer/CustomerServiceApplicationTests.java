package net.safedata.microservices.training.customer;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// in-memory H2, so the test does not lock the '~/customers' file used by a running customer-service
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:customers-test;DB_CLOSE_DELAY=-1")
public class CustomerServiceApplicationTests {

	@Test
	public void contextLoads() {
	}
}
