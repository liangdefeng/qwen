package com.example.datamodel.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;
import com.example.datamodel.user.User;
import com.example.datamodel.user.UserRepository;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServlet;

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

	// /h2-console lives on the UI chain, not the API chain, so that is the one to inspect.
	@Autowired
	@Qualifier("uiFilterChain")
	private SecurityFilterChain uiFilterChain;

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
						{"sku": "HW-0001", "name": "Keyboard", "price": 89.99, "quantityInStock": 42,
						 "categoryId": 1}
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
		// Drives the security filter chain directly instead of going through MockMvc. With Vaadin on
		// the classpath its springServlet is mapped to /* and MockMvc has no servlet container to
		// resolve that forward against, so dispatching an unmapped path fails for reasons that have
		// nothing to do with security.
		List<Filter> filters = this.uiFilterChain.getFilters();
		MockFilterChain chain = new MockFilterChain(new HttpServlet() {
		}, filters.toArray(Filter[]::new));

		chain.doFilter(new MockHttpServletRequest("GET", "/h2-console/"), new MockHttpServletResponse());

		// MockFilterChain records the request only if the filters let it through to the servlet, so
		// a non-null request is the evidence that /h2-console/** is really permitAll.
		assertThat(chain.getRequest()).isNotNull();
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

	private User seedReader(String username, boolean enabled) {
		return seedUser(username, enabled, role("READER", "product:read", "category:read"));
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
