package com.example.datamodel.ui.security;

import java.util.List;

import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Component;

import com.example.datamodel.ui.api.ApiCallException;
import com.example.datamodel.ui.api.ApiClient;
import com.example.datamodel.ui.dto.MeResponse;

/**
 * Authenticates against the API rather than a local user store. The console has no database, so the
 * only authority on who a user is and what they may do is the API itself: the submitted credentials
 * are presented to {@code GET /api/me} over HTTP Basic, and a 200 means they are valid.
 *
 * <p>The password is used for that one call and then dropped — the token returned here carries no
 * credentials, so no plaintext ever reaches the session. Subsequent data calls go out under the
 * shared service account configured in {@code app.api.*}, and per-user access is enforced in the UI
 * by {@code @RolesAllowed} on each view using the authorities fetched here.
 */
@Component
public class ApiAuthenticationProvider implements AuthenticationProvider {

	private final ApiClient api;

	public ApiAuthenticationProvider(ApiClient api) {
		this.api = api;
	}

	@Override
	public Authentication authenticate(Authentication authentication) throws AuthenticationException {
		String username = authentication.getName();
		String password = String.valueOf(authentication.getCredentials());
		MeResponse me;
		try {
			me = this.api.authenticate(username, password);
		}
		catch (ApiCallException ex) {
			// Deliberately vague, and deliberately not distinguishing an unknown user from a wrong
			// password: the API answers 401 for both, and so do we.
			throw new BadCredentialsException("Bad credentials");
		}
		// The explicit <GrantedAuthority> witness keeps this a method reference; a lambda would
		// compile to a synthetic method the 100% gate would then require a test to reach.
		List<GrantedAuthority> authorities = me.authorities()
			.stream()
			.<GrantedAuthority>map(SimpleGrantedAuthority::new)
			.toList();
		return new UsernamePasswordAuthenticationToken(me.username(), null, authorities);
	}

	@Override
	public boolean supports(Class<?> authentication) {
		return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
	}

}
