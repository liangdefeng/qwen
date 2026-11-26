package com.example.datamodel.ui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.web.SecurityFilterChain;

import com.example.datamodel.ui.api.ApiClient;
import com.example.datamodel.ui.api.ApiProperties;
import com.example.datamodel.ui.security.ApiAuthenticationProvider;
import com.example.datamodel.ui.security.UiSecurityConfig;

@SpringBootTest
class UiApplicationTests {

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
		// The context starting is not the same as it being usable. These are the pieces that would
		// silently be missing if the wiring broke: the filter chain every request passes through,
		// the provider that authenticates against the API, and the bound configuration properties.
		assertThat(this.context.getBean(SecurityFilterChain.class)).isNotNull();
		assertThat(this.context.getBean(UiSecurityConfig.class)).isNotNull();
		assertThat(this.context.getBean(ApiAuthenticationProvider.class)).isNotNull();
		assertThat(this.context.getBean(ApiClient.class)).isNotNull();

		ApiProperties properties = this.context.getBean(ApiProperties.class);
		assertThat(properties.username()).isEqualTo("ui-service");
		assertThat(properties.baseUrl()).isEqualTo("http://localhost:8080");
	}

	@Test
	void shouldBootstrapApplication_whenMainIsInvoked() {
		// Exercises the real entry point with no web server. Vaadin's auto-configurations are
		// excluded because they inject a WebApplicationContext, which a non-web application does
		// not have; the real console always runs as a web app.
		assertThatCode(() -> UiApplication.main(new String[] { "--spring.main.web-application-type=none",
				"--spring.autoconfigure.exclude=" + VAADIN_AUTOCONFIGURATION }))
			.doesNotThrowAnyException();
	}

}
