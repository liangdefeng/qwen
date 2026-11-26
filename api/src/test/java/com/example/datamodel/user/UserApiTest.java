package com.example.datamodel.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;
import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "security-tester", authorities = { "user:read", "user:write" })
class UserApiTest {

	private static final String PASSWORD = "admin-password";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private UserRepository users;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Test
	void createsUserAndReturns201WithLocation() throws Exception {
		Role admin = this.roles.save(new Role("ADMIN", null));

		MvcResult result = this.mockMvc
			.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "admin", "password": "%s", "enabled": true, "roleIds": [%d]}
						""".formatted(PASSWORD, admin.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.username").value("admin"))
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
			.andExpect(jsonPath("$.createdAt").exists())
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/users/" + id);
	}

	@Test
	void storesABcryptHashAndNeverReturnsIt() throws Exception {
		MvcResult result = this.mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "admin", "password": "%s", "enabled": true, "roleIds": []}
					""".formatted(PASSWORD)))
			.andExpect(status().isCreated())
			.andReturn();

		String body = result.getResponse().getContentAsString();
		// No field of the response may carry the credential, hashed or otherwise.
		assertThat(body).doesNotContain(PASSWORD).doesNotContain("password").doesNotContain("$2a$");

		// JsonPath reads a whole number as an Integer, so go through Number rather than casting.
		Number id = JsonPath.read(body, "$.id");
		User stored = this.users.findById(id.longValue()).orElseThrow();
		assertThat(stored.getPasswordHash()).isNotEqualTo(PASSWORD);
		assertThat(stored.getPasswordHash()).startsWith("$2a$");
		assertThat(this.passwordEncoder.matches(PASSWORD, stored.getPasswordHash())).isTrue();
	}

	@Test
	void listsUsersAsAPagedModel() throws Exception {
		this.users.save(new User("admin", "$2a$10$notarealhash", true));
		this.users.save(new User("editor", "$2a$10$notarealhash", true));
		this.users.save(new User("viewer", "$2a$10$notarealhash", false));

		this.mockMvc.perform(get("/api/users").param("page", "0").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			// Default sort is by username.
			.andExpect(jsonPath("$.content[0].username").value("admin"))
			.andExpect(jsonPath("$.content[1].username").value("editor"))
			.andExpect(jsonPath("$.page.size").value(2))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returnsUser_whenIdExists() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		User saved = new User("viewer", "$2a$10$notarealhash", true);
		saved.getRoles().add(reader);
		this.users.save(saved);

		this.mockMvc.perform(get("/api/users/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.username").value("viewer"))
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.roles[0]").value("READER"));
	}

	@Test
	void returns404ProblemDetailForUnknownUser() throws Exception {
		this.mockMvc.perform(get("/api/users/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("User 999999 not found"));
	}

	@Test
	void rejectsBlankUsernameWith400AndFieldErrors() throws Exception {
		this.mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "  ", "password": "%s", "enabled": true, "roleIds": []}
					""".formatted(PASSWORD)))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.username").exists());
	}

	@Test
	void rejectsAPasswordShorterThanTheMinimumWith400() throws Exception {
		this.mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "admin", "password": "short", "enabled": true, "roleIds": []}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").exists());

		assertThat(this.users.findAll()).isEmpty();
	}

	@Test
	void rejectsAMissingPasswordOnCreateWith400() throws Exception {
		// Unlike the update body, the create body requires a password: there is nothing to keep.
		this.mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "admin", "enabled": true, "roleIds": []}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").exists());
	}

	@Test
	void returns409WhenUsernameAlreadyExists() throws Exception {
		this.users.save(new User("admin", "$2a$10$notarealhash", true));

		this.mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "admin", "password": "%s", "enabled": true, "roleIds": []}
					""".formatted(PASSWORD)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail").value("A user named 'admin' already exists"));
	}

	@Test
	void returns404WhenAssigningAnUnknownRole() throws Exception {
		this.mockMvc.perform(post("/api/users").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"username": "admin", "password": "%s", "enabled": true, "roleIds": [999999]}
					""".formatted(PASSWORD)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Role 999999 not found"));
	}

	@Test
	void keepsTheExistingPassword_whenUpdateOmitsIt() throws Exception {
		User saved = this.users.save(new User("admin", "$2a$10$original", true));
		Role admin = this.roles.save(new Role("ADMIN", null));

		this.mockMvc
			.perform(put("/api/users/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "admin", "enabled": false, "roleIds": [%d]}
						""".formatted(admin.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.enabled").value(false))
			.andExpect(jsonPath("$.roles[0]").value("ADMIN"));

		// Disabling an account must not require knowing its password, nor wipe the hash.
		assertThat(this.users.findById(saved.getId()).orElseThrow().getPasswordHash()).isEqualTo("$2a$10$original");
	}

	@Test
	void rotatesThePassword_whenUpdateSuppliesOne() throws Exception {
		User saved = this.users.save(new User("admin", "$2a$10$original", true));

		this.mockMvc
			.perform(put("/api/users/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "admin", "password": "rotated-password", "enabled": true, "roleIds": []}
						"""))
			.andExpect(status().isOk());

		String hash = this.users.findById(saved.getId()).orElseThrow().getPasswordHash();
		assertThat(hash).isNotEqualTo("$2a$10$original");
		assertThat(this.passwordEncoder.matches("rotated-password", hash)).isTrue();
	}

	@Test
	void rejectsAnUpdatePasswordThatIsTooShort() throws Exception {
		User saved = this.users.save(new User("admin", "$2a$10$original", true));

		this.mockMvc
			.perform(put("/api/users/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "admin", "password": "short", "enabled": true, "roleIds": []}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.password").exists());

		assertThat(this.users.findById(saved.getId()).orElseThrow().getPasswordHash())
			.isEqualTo("$2a$10$original");
	}

	@Test
	void replacesTheWholeRoleSet_whenUpdatingUser() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		Role admin = this.roles.save(new Role("ADMIN", null));
		User saved = new User("viewer", "$2a$10$original", true);
		saved.getRoles().add(reader);
		this.users.save(saved);

		this.mockMvc
			.perform(put("/api/users/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "viewer", "enabled": true, "roleIds": [%d]}
						""".formatted(admin.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.roles.length()").value(1))
			.andExpect(jsonPath("$.roles[0]").value("ADMIN"));
	}

	@Test
	void rejectsUpdateThatCollidesWithAnotherUsername() throws Exception {
		this.users.save(new User("admin", "$2a$10$notarealhash", true));
		User other = this.users.save(new User("editor", "$2a$10$notarealhash", true));

		this.mockMvc
			.perform(put("/api/users/{id}", other.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "admin", "enabled": true, "roleIds": []}
						"""))
			.andExpect(status().isConflict());
	}

	@Test
	void returns404WhenUpdatingUnknownUser() throws Exception {
		this.mockMvc
			.perform(put("/api/users/{id}", 999999).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"username": "admin", "enabled": true, "roleIds": []}
						"""))
			.andExpect(status().isNotFound());
	}

	@Test
	void deletesUserAndReturns204() throws Exception {
		User saved = this.users.save(new User("admin", "$2a$10$notarealhash", true));

		this.mockMvc.perform(delete("/api/users/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.users.findById(saved.getId())).isEmpty();
	}

	@Test
	void returns404WhenDeletingUnknownUser() throws Exception {
		this.mockMvc.perform(delete("/api/users/{id}", 999999)).andExpect(status().isNotFound());
	}

}
