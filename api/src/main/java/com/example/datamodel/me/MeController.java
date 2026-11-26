package com.example.datamodel.me;

import java.util.List;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Answers "who am I, and what may I do?" for the already-authenticated caller.
 *
 * <p>Requires no permission of its own — only authentication, which the catch-all rule in
 * {@code SecurityConfig} already enforces. That is the point: any caller the console can log in as
 * must be able to discover their own authorities.
 *
 * <p>Reads straight off the {@link Authentication} rather than re-querying the user, because the
 * token already carries exactly the authorities {@code SecurityUser} derived from the database.
 */
@RestController
@RequestMapping("/api/me")
public class MeController {

	@GetMapping
	public MeResponse me(Authentication authentication) {
		List<String> authorities = authentication.getAuthorities()
			.stream()
			.map(GrantedAuthority::getAuthority)
			.sorted()
			.toList();
		return new MeResponse(authentication.getName(), authorities);
	}

}
