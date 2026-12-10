package net.safedata.microservices.training.billing;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// in-memory H2, so the test does not lock the '~/billing' file used by a running billing-service
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:billing-test;DB_CLOSE_DELAY=-1")
public class BillingServiceApplicationTests {

	@Test
	public void contextLoads() {
	}
}
