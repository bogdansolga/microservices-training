package net.safedata.microservices.training.customer;

import net.safedata.microservices.training.helper.LocalKafka;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

// in-memory H2, so the test does not lock the '~/customers' file used by a running customer-service
@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:customers-test;DB_CLOSE_DELAY=-1")
public class CustomerServiceApplicationTests {

	// the context connects to Kafka: the local one, started by run-all.sh when 9092 is closed
	@BeforeAll
	static void kafka() {
		LocalKafka.ensureRunning();
	}

	@Test
	public void contextLoads() {
	}
}
