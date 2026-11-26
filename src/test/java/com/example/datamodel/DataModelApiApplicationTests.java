package com.example.datamodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;

import com.example.datamodel.security.SecurityConfig;

@SpringBootTest
@ActiveProfiles("test")
class DataModelApiApplicationTests {

	/** Vaadin's auto-configurations, every one of which assumes a servlet web application. */
	private static final String VAADIN_AUTOCONFIGURATION = String.join(",",
			"com.vaadin.flow.spring.SpringBootAutoConfiguration",
			"com.vaadin.flow.spring.SpringSecurityAutoConfiguration",
			"com.vaadin.flow.spring.VaadinApplicationConfiguration", "com.vaadin.flow.spring.VaadinScopesConfig",
			"com.vaadin.flow.spring.VaadinServletConfiguration");

	@Autowired
	private ApplicationContext context;

	@Test
	void contextLoads() {
		// The context starting is not the same as it being usable: the security filter chains are
		// what every request now passes through, so assert both were actually assembled. They are
		// looked up by name because there is no longer a single SecurityFilterChain bean.
		assertThat(this.context.getBean("apiFilterChain", SecurityFilterChain.class)).isNotNull();
		assertThat(this.context.getBean("uiFilterChain", SecurityFilterChain.class)).isNotNull();
		assertThat(this.context.getBean(SecurityConfig.class)).isNotNull();
	}

	@Test
	void shouldBootstrapApplication_whenMainIsInvoked() {
		// Exercises the real entry point. No web server is started, and the run is pointed at its
		// own in-memory database so that its create-drop cycle cannot wipe the schema other test
		// contexts are using. The context is closed by the shutdown hook at JVM exit.
		//
		// Vaadin's auto-configurations are excluded because they inject a WebApplicationContext and
		// cannot start in a non-web application; the real entry point always runs as a web app.
		assertThatCode(() -> DataModelApiApplication.main(
				new String[] { "--spring.main.web-application-type=none",
						"--spring.datasource.url=jdbc:h2:mem:bootstrap-probe;DB_CLOSE_DELAY=-1",
						"--spring.sql.init.mode=never",
						"--spring.autoconfigure.exclude=" + VAADIN_AUTOCONFIGURATION }))
			.doesNotThrowAnyException();
	}

}
