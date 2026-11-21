package com.example.datamodel.role;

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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;
import com.example.datamodel.user.User;
import com.example.datamodel.user.UserRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "security-tester", authorities = { "role:read", "role:write" })
class RoleApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private PermissionRepository permissions;

	@Autowired
	private UserRepository users;

	@Autowired
	private EntityManager entityManager;

	@Test
	void createsRoleWithItsPermissionsAndReturns201WithLocation() throws Exception {
		Permission read = this.permissions.save(new Permission("product:read", null));
		Permission write = this.permissions.save(new Permission("product:write", null));

		MvcResult result = this.mockMvc
			.perform(post("/api/roles").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "CATALOGUE_EDITOR", "description": "Maintains the catalogue",
						 "permissionIds": [%d, %d]}
						""".formatted(read.getId(), write.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("CATALOGUE_EDITOR"))
			// Sorted, so the order does not depend on the join table.
			.andExpect(jsonPath("$.permissions.length()").value(2))
			.andExpect(jsonPath("$.permissions[0]").value("product:read"))
			.andExpect(jsonPath("$.permissions[1]").value("product:write"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/roles/" + id);
	}

	@Test
	void listsRolesAsAPagedModel() throws Exception {
		this.roles.save(new Role("READER", null));
		this.roles.save(new Role("ADMIN", null));
		this.roles.save(new Role("CATALOGUE_EDITOR", null));

		this.mockMvc.perform(get("/api/roles").param("page", "0").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			// Default sort is by name.
			.andExpect(jsonPath("$.content[0].name").value("ADMIN"))
			.andExpect(jsonPath("$.content[1].name").value("CATALOGUE_EDITOR"))
			.andExpect(jsonPath("$.page.size").value(2))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returnsRoleWithItsPermissionNames_whenIdExists() throws Exception {
		Permission read = this.permissions.save(new Permission("product:read", null));
		Role saved = new Role("READER", "Read only");
		saved.getPermissions().add(read);
		this.roles.save(saved);

		this.mockMvc.perform(get("/api/roles/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("READER"))
			.andExpect(jsonPath("$.description").value("Read only"))
			.andExpect(jsonPath("$.permissions[0]").value("product:read"));
	}

	@Test
	void returns404ProblemDetailForUnknownRole() throws Exception {
		this.mockMvc.perform(get("/api/roles/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Role 999999 not found"));
	}

	@Test
	void rejectsBlankNameWith400AndFieldErrors() throws Exception {
		this.mockMvc.perform(post("/api/roles").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "  ", "permissionIds": []}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.name").exists());
	}

	@Test
	void rejectsARoleThatOmitsPermissionIdsWith400() throws Exception {
		// permissionIds replaces the whole set, so omitting it is ambiguous rather than "no change".
		this.mockMvc.perform(post("/api/roles").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "READER", "description": "no permission list"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.permissionIds").exists());
	}

	@Test
	void acceptsARoleWithAnEmptyPermissionList() throws Exception {
		this.mockMvc.perform(post("/api/roles").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "NO_ACCESS", "description": "grants nothing", "permissionIds": []}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.permissions.length()").value(0));
	}

	@Test
	void returns409WhenNameAlreadyExists() throws Exception {
		this.roles.save(new Role("READER", null));

		this.mockMvc.perform(post("/api/roles").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "READER", "permissionIds": []}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail").value("A role named 'READER' already exists"));
	}

	@Test
	void returns404WhenGrantingAnUnknownPermission() throws Exception {
		this.mockMvc.perform(post("/api/roles").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "READER", "permissionIds": [999999]}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Permission 999999 not found"));
	}

	@Test
	void updatesRoleAndReplacesItsWholePermissionSet() throws Exception {
		Permission read = this.permissions.save(new Permission("product:read", null));
		Permission write = this.permissions.save(new Permission("product:write", null));
		Role saved = new Role("READER", "before");
		saved.getPermissions().add(read);
		this.roles.save(saved);

		this.mockMvc
			.perform(put("/api/roles/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "CATALOGUE_EDITOR", "description": "after", "permissionIds": [%d]}
						""".formatted(write.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("CATALOGUE_EDITOR"))
			.andExpect(jsonPath("$.description").value("after"))
			// The read permission is gone: PUT replaces the set rather than adding to it.
			.andExpect(jsonPath("$.permissions.length()").value(1))
			.andExpect(jsonPath("$.permissions[0]").value("product:write"));
	}

	@Test
	void rejectsUpdateThatCollidesWithAnotherRoleName() throws Exception {
		this.roles.save(new Role("ADMIN", null));
		Role other = this.roles.save(new Role("READER", null));

		this.mockMvc
			.perform(put("/api/roles/{id}", other.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "ADMIN", "permissionIds": []}
						"""))
			.andExpect(status().isConflict());
	}

	@Test
	void deletesRoleAndReturns204() throws Exception {
		Role saved = this.roles.save(new Role("READER", null));

		this.mockMvc.perform(delete("/api/roles/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.roles.findById(saved.getId())).isEmpty();
	}

	@Test
	void returns404WhenDeletingUnknownRole() throws Exception {
		this.mockMvc.perform(delete("/api/roles/{id}", 999999)).andExpect(status().isNotFound());
	}

	@Test
	void refusesToDeleteRoleThatIsStillAssignedToAUser() throws Exception {
		Role saved = this.roles.save(new Role("READER", null));
		User reader = new User("viewer", "$2a$10$notarealhash", true);
		reader.getRoles().add(saved);
		this.users.save(reader);

		// Empty the persistence context so the delete is issued against the database, the way a
		// separate HTTP request would, and the join table's foreign key is what rejects it.
		this.entityManager.flush();
		this.entityManager.clear();

		this.mockMvc.perform(delete("/api/roles/{id}", saved.getId()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));

		this.entityManager.clear();

		assertThat(this.roles.existsById(saved.getId())).isTrue();
	}

}
