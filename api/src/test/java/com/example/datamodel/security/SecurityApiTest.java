package com.example.datamodel.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;
import com.example.datamodel.user.User;
import com.example.datamodel.user.UserRepository;

/**
 * End-to-end tests for the access-control layer: authentication over HTTP Basic against the
 * {@code users} table, and authorization by the permission names a caller's roles grant.
 *
 * <p>Deliberately has no class-level {@code @WithMockUser} — the point is to exercise the real
 * filter chain, including its rejections.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SecurityApiTest {

	private static final String PASSWORD = "viewer-password";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository users;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private PermissionRepository permissions;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private UserDetailsService userDetailsService;

	@Test
	void returns401WithAChallenge_whenNoCredentialsAreSupplied() throws Exception {
		this.mockMvc.perform(get("/api/products"))
			.andExpect(status().isUnauthorized())
			.andExpect(header().string("WWW-Authenticate", containsString("Basic")));
	}

	@Test
	void returns401_whenThePasswordDoesNotMatch() throws Exception {
		seedReader("viewer", true);

		this.mockMvc.perform(get("/api/products").with(httpBasic("viewer", "not-the-password")))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void returns401_whenTheUserDoesNotExist() throws Exception {
		this.mockMvc.perform(get("/api/products").with(httpBasic("ghost", PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void returns401_whenTheUserIsDisabledEvenWithTheRightPassword() throws Exception {
		seedReader("viewer", false);

		// isEnabled is checked before the password is compared, so a correct password still fails.
		this.mockMvc.perform(get("/api/products").with(httpBasic("viewer", PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	void allowsTheRequest_whenTheCallerHoldsTheRequiredPermission() throws Exception {
		seedReader("viewer", true);

		this.mockMvc.perform(get("/api/products").with(httpBasic("viewer", PASSWORD))).andExpect(status().isOk());
	}

	@Test
	void returns403_whenTheCallerIsAuthenticatedButLacksThePermission() throws Exception {
		seedReader("viewer", true);

		// READER carries product:read but not product:write.
		this.mockMvc
			.perform(post("/api/products").with(httpBasic("viewer", PASSWORD))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"skus": ["HW-0001"], "name": "Keyboard", "price": 89.99, "quantityInStock": 42,
						 "categoryId": 1}
						"""))
			.andExpect(status().isForbidden());
	}

	@Test
	void keepsCustomerWritesAwayFromReaders() throws Exception {
		seedReader("viewer", true);

		// READER carries customer:read but not customer:write. The GET rule has to win over the
		// catch-all /api/customers/** rule, which is what its declaration order in SecurityConfig
		// guarantees - first match wins.
		this.mockMvc.perform(get("/api/customers").with(httpBasic("viewer", PASSWORD)))
			.andExpect(status().isOk());
		this.mockMvc
			.perform(post("/api/customers").with(httpBasic("viewer", PASSWORD))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Ada Lovelace", "email": "ada@example.com"}
						"""))
			.andExpect(status().isForbidden());
	}

	@Test
	void keepsTheAdministrationEndpointsAwayFromNonAdministrators() throws Exception {
		seedReader("viewer", true);

		this.mockMvc.perform(get("/api/users").with(httpBasic("viewer", PASSWORD)))
			.andExpect(status().isForbidden());
		this.mockMvc.perform(get("/api/groups").with(httpBasic("viewer", PASSWORD)))
			.andExpect(status().isForbidden());
	}

	@Test
	void letsAnAdministratorReachTheAdministrationEndpoints() throws Exception {
		Role admin = role("ADMIN", "user:read", "user:write", "group:read", "group:write");
		seedUser("admin", true, admin);

		this.mockMvc.perform(get("/api/users").with(httpBasic("admin", PASSWORD))).andExpect(status().isOk());
		this.mockMvc.perform(get("/api/groups").with(httpBasic("admin", PASSWORD))).andExpect(status().isOk());
	}

	@Test
	void letsACallerWithOnlyGroupReadListGroupsButNotChangeThem() throws Exception {
		// Pins the read/write split for /api/groups specifically: a typo in either authority string
		// would silently lock everyone out of that endpoint rather than fail a test.
		Role groupReader = role("GROUP_READER", "group:read");
		seedUser("auditor", true, groupReader);

		this.mockMvc.perform(get("/api/groups").with(httpBasic("auditor", PASSWORD))).andExpect(status().isOk());
		this.mockMvc
			.perform(post("/api/groups").with(httpBasic("auditor", PASSWORD))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "AUDITORS", "roleIds": []}
						"""))
			.andExpect(status().isForbidden());
	}

	@Test
	void opensTheH2ConsoleWithoutAuthentication() throws Exception {
		// MockMvc has no H2 console servlet registered, so a 404 from the DispatcherServlet is the
		// evidence that the filter chain let the request through; a 401 would mean it did not.
		this.mockMvc.perform(get("/h2-console/")).andExpect(status().isNotFound());
	}

	@Test
	void derivesAuthoritiesFromRolesAndDeduplicatesSharedPermissions() {
		Permission read = this.permissions.save(new Permission("product:read", null));
		Role alpha = new Role("ALPHA", null);
		alpha.getPermissions().add(read);
		this.roles.save(alpha);
		Role beta = new Role("BETA", null);
		beta.getPermissions().add(read);
		this.roles.save(beta);
		seedUser("viewer", true, alpha, beta);

		UserDetails details = this.userDetailsService.loadUserByUsername("viewer");

		// Two roles granting the same permission must yield one authority, not two.
		assertThat(details.getAuthorities()).extracting(GrantedAuthority::getAuthority)
			.containsExactly("ROLE_ALPHA", "ROLE_BETA", "product:read");
	}

	@Test
	void exposesTheHashAndTheEnabledFlagToTheAuthenticationProvider() {
		seedReader("viewer", true);

		UserDetails details = this.userDetailsService.loadUserByUsername("viewer");

		assertThat(details.getUsername()).isEqualTo("viewer");
		// The provider compares against the stored hash, never against plaintext.
		assertThat(details.getPassword()).startsWith("$2a$");
		assertThat(this.passwordEncoder.matches(PASSWORD, details.getPassword())).isTrue();
		assertThat(details.isEnabled()).isTrue();
	}

	@Test
	void throwsUsernameNotFound_whenNoUserMatches() {
		assertThatThrownBy(() -> this.userDetailsService.loadUserByUsername("ghost"))
			.isInstanceOf(UsernameNotFoundException.class)
			.hasMessage("No user named 'ghost'");
	}

	@Test
	void reportsTheCallersOwnAuthorities_whenAskingMe() throws Exception {
		seedReader("viewer", true);

		// This is what the separate Vaadin console logs in against. No permission of its own is
		// required — only authentication — and the authorities come back sorted, so the console can
		// decide which views to open without ever touching the database.
		this.mockMvc.perform(get("/api/me").with(httpBasic("viewer", PASSWORD)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("viewer"))
			.andExpect(jsonPath("$.authorities").value(org.hamcrest.Matchers.containsInAnyOrder("ROLE_READER",
					"category:read", "product:read", "customer:read",
					// Not one of ours: Spring Security 7 adds a FactorGrantedAuthority recording
					// that password authentication succeeded. Harmless here, but it does mean the
					// authenticated token carries one more authority than SecurityUser derived.
					"FACTOR_PASSWORD")));
	}

	@Test
	void refusesMe_whenTheCallerIsNotAuthenticated() throws Exception {
		// /api/me needs no permission, but it must not be anonymous: it would leak nothing useful
		// and would let the console "log in" without credentials.
		this.mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
	}

	private User seedReader(String username, boolean enabled) {
		// Mirrors the READER role in data.sql, which is read-only across the catalogue.
		return seedUser(username, enabled, role("READER", "product:read", "category:read", "customer:read"));
	}

	private User seedUser(String username, boolean enabled, Role... grantedRoles) {
		User user = new User(username, this.passwordEncoder.encode(PASSWORD), enabled);
		for (Role role : grantedRoles) {
			user.getRoles().add(role);
		}
		return this.users.save(user);
	}

	private Role role(String name, String... permissionNames) {
		Role role = new Role(name, null);
		for (String permissionName : permissionNames) {
			role.getPermissions().add(this.permissions.save(new Permission(permissionName, null)));
		}
		return this.roles.save(role);
	}

}
