package com.example.datamodel.security;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.example.datamodel.ui.LoginView;
import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;

/**
 * Access control for the whole application, split into two filter chains because the API and the UI
 * have genuinely different requirements and cannot share one policy.
 *
 * <p><b>API chain</b> — stateless HTTP Basic against the {@code users} table, each endpoint
 * requiring a named permission that reaches the caller through their roles. It is matched to
 * {@code /api/**} only, so it never sees a Vaadin request.
 *
 * <p><b>UI chain</b> — session-based form login for the Vaadin views. Vaadin keeps server-side
 * component state in the session, so {@code STATELESS} is impossible here; that is precisely why the
 * two chains are separate rather than one compromise. CSRF is left enabled on this chain and
 * handled by Vaadin's own configurer.
 *
 * <p>Authorization is declared here rather than with {@code @PreAuthorize} so that the whole matrix
 * is readable in one place and a denial is answered by the filter chain rather than surfacing as an
 * exception from inside a service transaction.
 *
 * <p>The authority strings below are the seed permission names in {@code data.sql}; the two lists
 * must stay in step.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	@Bean
	@Order(1)
	public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
		http.securityMatcher("/api/**")
			// SonarQube java:S4502 flags this and it is accepted deliberately, not overlooked.
			// CSRF protection defends ambient authority — a session cookie a browser replays
			// automatically on a forged cross-site request. This chain sets no cookie and keeps no
			// session: it is SessionCreationPolicy.STATELESS and every request carries its own
			// HTTP Basic credentials, which an attacker's cross-site request cannot supply. There
			// is therefore nothing for a CSRF token to protect, and adding one would only impose a
			// handshake on every client. REVISIT THIS if cookie- or session-based authentication is
			// ever introduced, because the reasoning above stops holding the moment it is. The UI
			// chain below does keep CSRF enabled.
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.authorizeHttpRequests((requests) -> requests
				.requestMatchers(HttpMethod.GET, "/api/categories", "/api/categories/*")
				.hasAuthority("category:read")
				.requestMatchers("/api/categories/**")
				.hasAuthority("category:write")
				.requestMatchers(HttpMethod.GET, "/api/products", "/api/products/*")
				.hasAuthority("product:read")
				.requestMatchers("/api/products/**")
				.hasAuthority("product:write")
				.requestMatchers(HttpMethod.GET, "/api/permissions", "/api/permissions/*")
				.hasAuthority("permission:read")
				.requestMatchers("/api/permissions/**")
				.hasAuthority("permission:write")
				.requestMatchers(HttpMethod.GET, "/api/groups", "/api/groups/*")
				.hasAuthority("group:read")
				.requestMatchers("/api/groups/**")
				.hasAuthority("group:write")
				.requestMatchers(HttpMethod.GET, "/api/roles", "/api/roles/*")
				.hasAuthority("role:read")
				.requestMatchers("/api/roles/**")
				.hasAuthority("role:write")
				.requestMatchers(HttpMethod.GET, "/api/users", "/api/users/*")
				.hasAuthority("user:read")
				.requestMatchers("/api/users/**")
				.hasAuthority("user:write")
				.anyRequest()
				.authenticated())
			.httpBasic(Customizer.withDefaults());
		return http.build();
	}

	// Vaadin's configurer resolves the login URL from the ServletContext, so this chain can only be
	// built in a servlet web application. The non-web bootstrap probe starts the app with
	// web-application-type=none and would otherwise fail here.
	@Bean
	@Order(2)
	@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
	public SecurityFilterChain uiFilterChain(HttpSecurity http) throws Exception {
		http
			// Registered before Vaadin's own rules, which end in anyRequest().authenticated();
			// the first matching rule wins, so order here is load-bearing.
			//
			// /error must be permitted. The API chain answers an unauthenticated request with
			// sendError(401), and the container then dispatches that to /error — which does not
			// match /api/** and so lands on this chain. Left unpermitted, the API's 401 comes back
			// as a 302 to the login page. MockMvc performs no error dispatch, so no MockMvc test
			// can catch this; it is only visible against a real servlet container.
			//
			// Boot 4.1.2 registers no SecurityFilterChain of its own for the H2 console, so that
			// has to be opened here too or the dev console stops working.
			.authorizeHttpRequests((requests) -> requests.requestMatchers("/error", "/h2-console/**").permitAll())
			// The H2 console renders its UI inside a frame, which the default DENY policy blocks.
			.headers((headers) -> headers.frameOptions((frame) -> frame.sameOrigin()))
			.with(VaadinSecurityConfigurer.vaadin(), (vaadin) -> vaadin.loginView(LoginView.class));
		return http.build();
	}

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

}
