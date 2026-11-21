package com.example.datamodel;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class DataModelApiApplicationTests {

	@Test
	void contextLoads() {
	}

	@Test
	void shouldBootstrapApplication_whenMainIsInvoked() {
		// Exercises the real entry point. No web server is started, and the run is pointed at its
		// own in-memory database so that its create-drop cycle cannot wipe the schema other test
		// contexts are using. The context is closed by the shutdown hook at JVM exit.
		DataModelApiApplication.main(new String[] { "--spring.main.web-application-type=none",
				"--spring.datasource.url=jdbc:h2:mem:bootstrap-probe;DB_CLOSE_DELAY=-1",
				"--spring.sql.init.mode=never" });
	}

}
