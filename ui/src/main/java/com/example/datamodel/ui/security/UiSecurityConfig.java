package com.example.datamodel.ui.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

import com.example.datamodel.ui.LoginView;
import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;

/**
 * Security for the console: session-based form login, because Vaadin keeps server-side component
 * state in the session and cannot work statelessly.
 *
 * <p>There is exactly one chain here. That is the point of splitting the applications — the API's
 * stateless HTTP Basic chain and this one need opposite session policies, and keeping them in one
 * context meant two chains, an {@code /error} dispatch leaking from one into the other, and a
 * Vaadin-installed global {@code SecurityContextHolderStrategy} that broke {@code @WithMockUser}
 * across requests. Separate processes, separate policies, none of that.
 *
 * <p>Vaadin 25 has no {@code VaadinWebSecurity}; the configurer below is its replacement. It leaves
 * CSRF enabled and handles Vaadin's internal requests itself, and it applies the
 * {@code @RolesAllowed}/{@code @AnonymousAllowed} annotation on each view.
 */
@Configuration
@EnableWebSecurity
public class UiSecurityConfig {

	private final ApiAuthenticationProvider authenticationProvider;

	public UiSecurityConfig(ApiAuthenticationProvider authenticationProvider) {
		this.authenticationProvider = authenticationProvider;
	}

	// Vaadin's configurer resolves the login URL from the ServletContext, so the chain can only be
	// built in a servlet web application. The non-web bootstrap probe would otherwise fail here.
	@Bean
	@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
	public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
		http.authenticationProvider(this.authenticationProvider)
			.with(VaadinSecurityConfigurer.vaadin(), (vaadin) -> vaadin.loginView(LoginView.class));
		return http.build();
	}

}
