package com.example.datamodel.permission;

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

import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "security-tester", authorities = { "permission:read", "permission:write" })
class PermissionApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private PermissionRepository permissions;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private EntityManager entityManager;

	@Test
	void createsPermissionAndReturns201WithLocation() throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/permissions").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "product:read", "description": "Read products"}
						"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("product:read"))
			.andExpect(jsonPath("$.description").value("Read products"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/permissions/" + id);
	}

	@Test
	void listsPermissionsAsAPagedModel() throws Exception {
		this.permissions.save(new Permission("product:read", null));
		this.permissions.save(new Permission("category:read", null));
		this.permissions.save(new Permission("product:write", null));

		this.mockMvc.perform(get("/api/permissions").param("page", "0").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			// Default sort is by name.
			.andExpect(jsonPath("$.content[0].name").value("category:read"))
			.andExpect(jsonPath("$.content[1].name").value("product:read"))
			.andExpect(jsonPath("$.page.size").value(2))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returnsPermission_whenIdExists() throws Exception {
		Permission saved = this.permissions.save(new Permission("product:read", "Read products"));

		this.mockMvc.perform(get("/api/permissions/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("product:read"))
			.andExpect(jsonPath("$.description").value("Read products"));
	}

	@Test
	void returns404ProblemDetailForUnknownPermission() throws Exception {
		this.mockMvc.perform(get("/api/permissions/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Permission 999999 not found"));
	}

	@Test
	void rejectsBlankNameWith400AndFieldErrors() throws Exception {
		this.mockMvc
			.perform(post("/api/permissions").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "   ", "description": "missing a name"}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.name").exists());
	}

	@Test
	void returns409WhenNameAlreadyExists() throws Exception {
		this.permissions.save(new Permission("product:read", null));

		this.mockMvc
			.perform(post("/api/permissions").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "product:read", "description": "a duplicate"}
						"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail").value("A permission named 'product:read' already exists"));
	}

	@Test
	void updatesPermissionInPlace() throws Exception {
		Permission saved = this.permissions.save(new Permission("product:read", "before"));

		this.mockMvc
			.perform(put("/api/permissions/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "product:view", "description": "after"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("product:view"))
			.andExpect(jsonPath("$.description").value("after"));
	}

	@Test
	void rejectsUpdateThatCollidesWithAnotherPermissionName() throws Exception {
		this.permissions.save(new Permission("product:read", null));
		Permission other = this.permissions.save(new Permission("product:write", null));

		this.mockMvc
			.perform(put("/api/permissions/{id}", other.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "product:read", "description": "collides"}
						"""))
			.andExpect(status().isConflict());
	}

	@Test
	void deletesPermissionAndReturns204() throws Exception {
		Permission saved = this.permissions.save(new Permission("product:read", null));

		this.mockMvc.perform(delete("/api/permissions/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.permissions.findById(saved.getId())).isEmpty();
	}

	@Test
	void returns404WhenDeletingUnknownPermission() throws Exception {
		this.mockMvc.perform(delete("/api/permissions/{id}", 999999)).andExpect(status().isNotFound());
	}

	@Test
	void refusesToDeletePermissionThatIsStillGrantedToARole() throws Exception {
		Permission saved = this.permissions.save(new Permission("product:read", null));
		Role reader = new Role("READER", null);
		reader.getPermissions().add(saved);
		this.roles.save(reader);

		// Empty the persistence context so the delete is issued against the database, the way a
		// separate HTTP request would, and the join table's foreign key is what rejects it.
		this.entityManager.flush();
		this.entityManager.clear();

		this.mockMvc.perform(delete("/api/permissions/{id}", saved.getId()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));

		// The rejected delete leaves a pending removal in the shared persistence context; clearing
		// it stops the next query from re-running that already-failed statement.
		this.entityManager.clear();

		assertThat(this.permissions.existsById(saved.getId())).isTrue();
	}

	@Test
	void acceptsANullDescription_whenCreatingPermission() throws Exception {
		this.mockMvc.perform(post("/api/permissions").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "product:read"}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.name").value("product:read"));

		assertThat(this.permissions.findAll()).hasSize(1);
		assertThat(this.permissions.findAll().get(0).getDescription()).isNull();
	}

}
