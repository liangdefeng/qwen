package com.example.datamodel.ui.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import com.example.datamodel.ui.api.ApiCallException;
import com.example.datamodel.ui.api.ApiClient;
import com.example.datamodel.ui.dto.MeResponse;

@ExtendWith(MockitoExtension.class)
class ApiAuthenticationProviderTest {

	@Mock
	private ApiClient api;

	private ApiAuthenticationProvider provider;

	@BeforeEach
	void createProvider() {
		this.provider = new ApiAuthenticationProvider(this.api);
	}

	@Test
	void shouldGrantTheAuthoritiesTheApiReports_whenCredentialsAreValid() {
		given(this.api.authenticate("admin", "admin-password"))
			.willReturn(new MeResponse("admin", List.of("ROLE_ADMIN", "category:read", "user:write")));

		Authentication result = this.provider
			.authenticate(UsernamePasswordAuthenticationToken.unauthenticated("admin", "admin-password"));

		assertThat(result.getName()).isEqualTo("admin");
		assertThat(result.getAuthorities()).extracting(GrantedAuthority::getAuthority)
			.containsExactly("ROLE_ADMIN", "category:read", "user:write");
		// The plaintext is used for the one API call and then dropped: nothing retains it, so it
		// never reaches the HTTP session.
		assertThat(result.getCredentials()).isNull();
		assertThat(result.isAuthenticated()).isTrue();
	}

	@Test
	void shouldThrowBadCredentials_whenTheApiRejectsThem() {
		given(this.api.authenticate("admin", "wrong")).willThrow(new ApiCallException(401, "Unauthorized"));

		assertThatThrownBy(
				() -> this.provider.authenticate(UsernamePasswordAuthenticationToken.unauthenticated("admin", "wrong")))
			.isInstanceOf(BadCredentialsException.class)
			// Vague on purpose, and the same for an unknown user as for a wrong password.
			.hasMessage("Bad credentials");
	}

	@Test
	void shouldSupportOnlyUsernamePasswordTokens() {
		assertThat(this.provider.supports(UsernamePasswordAuthenticationToken.class)).isTrue();
		assertThat(this.provider.supports(String.class)).isFalse();
	}

}
