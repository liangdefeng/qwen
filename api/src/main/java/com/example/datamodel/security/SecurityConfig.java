package com.example.datamodel.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Access control for the whole API: stateless HTTP Basic against the {@code users} table, with each
 * endpoint requiring a named permission that reaches the caller through their roles.
 *
 * <p>Authorization is declared here rather than with {@code @PreAuthorize} so that the whole access
 * matrix is readable in one place and so that a denial is answered by the filter chain — the same
 * place that answers an authentication failure — instead of surfacing as an exception from inside a
 * service transaction.
 *
 * <p>The authority strings below are the seed permission names in {@code data.sql}; the two lists
 * must stay in step.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

	@Bean
	public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
		http
			// SonarQube java:S4502 flags this and it is accepted deliberately, not overlooked.
			// CSRF protection defends ambient authority — a session cookie a browser replays
			// automatically on a forged cross-site request. This API sets no cookie and keeps no
			// session: it is SessionCreationPolicy.STATELESS and every request carries its own
			// HTTP Basic credentials, which an attacker's cross-site request cannot supply. There
			// is therefore nothing for a CSRF token to protect, and adding one would only impose a
			// handshake on every client. REVISIT THIS if cookie- or session-based authentication is
			// ever introduced, because the reasoning above stops holding the moment it is.
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			// The H2 console renders its UI inside a frame, which the default DENY policy blocks.
			.headers((headers) -> headers.frameOptions((frame) -> frame.sameOrigin()))
			.authorizeHttpRequests((requests) -> requests
				// Boot registers no SecurityFilterChain of its own for the console in 4.1.3, so it
				// has to be opened here or the dev console stops working.
				.requestMatchers("/h2-console/**")
				.permitAll()
				.requestMatchers(HttpMethod.GET, "/api/categories", "/api/categories/*")
				.hasAuthority("category:read")
				.requestMatchers("/api/categories/**")
				.hasAuthority("category:write")
				.requestMatchers(HttpMethod.GET, "/api/products", "/api/products/*")
				.hasAuthority("product:read")
				.requestMatchers("/api/products/**")
				.hasAuthority("product:write")
				.requestMatchers(HttpMethod.GET, "/api/customers", "/api/customers/*")
				.hasAuthority("customer:read")
				.requestMatchers("/api/customers/**")
				.hasAuthority("customer:write")
				// Only the two GET shapes are reads; /api/orders/{id}/status is a write and falls
				// through to the catch-all below.
				.requestMatchers(HttpMethod.GET, "/api/orders", "/api/orders/*")
				.hasAuthority("order:read")
				.requestMatchers("/api/orders/**")
				.hasAuthority("order:write")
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

	@Bean
	public PasswordEncoder passwordEncoder() {
		return new BCryptPasswordEncoder();
	}

}
