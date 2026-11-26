package com.example.datamodel.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser(username = "security-tester", authorities = { "group:read", "group:write" })
class GroupApiTest {

	// Vaadin's Spring integration installs a JVM-global SecurityContextHolderStrategy that resolves
	// the context from the current Vaadin UI. Under this stateless chain it leaves the thread-local
	// cleared once a request finishes, so the class-level @WithMockUser survives only the first
	// dispatch. A test issuing several requests must re-establish the context on each one.
	private static RequestPostProcessor tester() {
		return user("security-tester")
			.authorities(Stream.of("group:read", "group:write")
				.map(SimpleGrantedAuthority::new)
				.toArray(GrantedAuthority[]::new));
	}

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private GroupRepository groups;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private EntityManager entityManager;

	@Test
	void createsGroupWithItsRolesAndReturns201WithLocation() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		Role admin = this.roles.save(new Role("ADMIN", null));

		MvcResult result = this.mockMvc
			.perform(post("/api/groups").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "SUPERVISORS", "description": "Senior staff", "roleIds": [%d, %d]}
						""".formatted(reader.getId(), admin.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("SUPERVISORS"))
			// Sorted, so the order does not depend on the join table.
			.andExpect(jsonPath("$.roles.length()").value(2))
			.andExpect(jsonPath("$.roles[0]").value("ADMIN"))
			.andExpect(jsonPath("$.roles[1]").value("READER"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/groups/" + id);
	}

	@Test
	void listsGroupsAsAPagedModel() throws Exception {
		this.groups.save(new Group("SUPERVISORS", null));
		this.groups.save(new Group("AUDITORS", null));
		this.groups.save(new Group("CATALOGUE_TEAM", null));

		this.mockMvc.perform(get("/api/groups").param("page", "0").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			// Default sort is by name.
			.andExpect(jsonPath("$.content[0].name").value("AUDITORS"))
			.andExpect(jsonPath("$.content[1].name").value("CATALOGUE_TEAM"))
			.andExpect(jsonPath("$.page.size").value(2))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returnsGroupWithItsRoleNames_whenIdExists() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		Group saved = new Group("AUDITORS", "Read only reviewers");
		saved.getRoles().add(reader);
		this.groups.save(saved);

		this.mockMvc.perform(get("/api/groups/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("AUDITORS"))
			.andExpect(jsonPath("$.description").value("Read only reviewers"))
			.andExpect(jsonPath("$.roles[0]").value("READER"));
	}

	@Test
	void returns404ProblemDetailForUnknownGroup() throws Exception {
		this.mockMvc.perform(get("/api/groups/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Group 999999 not found"));
	}

	@Test
	void rejectsBlankNameWith400AndFieldErrors() throws Exception {
		this.mockMvc.perform(post("/api/groups").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "  ", "roleIds": []}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.name").exists());
	}

	@Test
	void rejectsAGroupThatOmitsRoleIdsWith400() throws Exception {
		// roleIds replaces the whole set, so omitting it is ambiguous rather than "no change".
		this.mockMvc.perform(post("/api/groups").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "AUDITORS", "description": "no role list"}
					"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.roleIds").exists());
	}

	@Test
	void acceptsAGroupWithAnEmptyRoleList() throws Exception {
		this.mockMvc.perform(post("/api/groups").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "EMPTY", "description": "grants nothing yet", "roleIds": []}
					"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.roles.length()").value(0));
	}

	@Test
	void returns409WhenNameAlreadyExists() throws Exception {
		this.groups.save(new Group("AUDITORS", null));

		this.mockMvc.perform(post("/api/groups").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "AUDITORS", "roleIds": []}
					"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail").value("A group named 'AUDITORS' already exists"));
	}

	@Test
	void returns404WhenAssigningAnUnknownRole() throws Exception {
		this.mockMvc.perform(post("/api/groups").contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "AUDITORS", "roleIds": [999999]}
					"""))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Role 999999 not found"));
	}

	@Test
	void updatesGroupAndReplacesItsWholeRoleSet() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		Role admin = this.roles.save(new Role("ADMIN", null));
		Group saved = new Group("AUDITORS", "before");
		saved.getRoles().add(reader);
		this.groups.save(saved);

		this.mockMvc
			.perform(put("/api/groups/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "SUPERVISORS", "description": "after", "roleIds": [%d]}
						""".formatted(admin.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("SUPERVISORS"))
			.andExpect(jsonPath("$.description").value("after"))
			// READER is gone: PUT replaces the set rather than adding to it.
			.andExpect(jsonPath("$.roles.length()").value(1))
			.andExpect(jsonPath("$.roles[0]").value("ADMIN"));
	}

	@Test
	void rejectsUpdateThatCollidesWithAnotherGroupName() throws Exception {
		this.groups.save(new Group("SUPERVISORS", null));
		Group other = this.groups.save(new Group("AUDITORS", null));

		this.mockMvc
			.perform(put("/api/groups/{id}", other.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "SUPERVISORS", "roleIds": []}
						"""))
			.andExpect(status().isConflict());
	}

	@Test
	void deletesGroupAndReturns204ButLeavesItsRolesAlone() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		Group saved = new Group("AUDITORS", null);
		saved.getRoles().add(reader);
		this.groups.save(saved);
		this.entityManager.flush();
		this.entityManager.clear();

		this.mockMvc.perform(delete("/api/groups/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.groups.findById(saved.getId())).isEmpty();
		// Deleting a group unlinks its roles; it must not delete them.
		assertThat(this.roles.existsById(reader.getId())).isTrue();
	}

	@Test
	void returns404WhenDeletingUnknownGroup() throws Exception {
		this.mockMvc.perform(delete("/api/groups/{id}", 999999)).andExpect(status().isNotFound());
	}

	@Test
	void holdsTheSameRoleInSeveralGroups_whenBothDirectionsOfTheAssociationAreUsed() throws Exception {
		Role reader = this.roles.save(new Role("READER", null));
		Role editor = this.roles.save(new Role("CATALOGUE_EDITOR", null));

		// One group holding several roles...
		this.mockMvc.perform(post("/api/groups").with(tester()).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "CATALOGUE_TEAM", "roleIds": [%d, %d]}
					""".formatted(editor.getId(), reader.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.roles.length()").value(2));

		// ...and the same READER role appearing in a second and a third group.
		this.mockMvc.perform(post("/api/groups").with(tester()).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "AUDITORS", "roleIds": [%d]}
					""".formatted(reader.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.roles[0]").value("READER"));

		this.mockMvc.perform(post("/api/groups").with(tester()).contentType(MediaType.APPLICATION_JSON)
			.content("""
					{"name": "SUPERVISORS", "roleIds": [%d]}
					""".formatted(reader.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.roles[0]").value("READER"));

		this.entityManager.flush();
		this.entityManager.clear();

		// Three join rows for READER across three groups, read back through the entity graph.
		Long readerMemberships = this.entityManager
			.createQuery("select count(g) from Group g join g.roles r where r.id = :roleId", Long.class)
			.setParameter("roleId", reader.getId())
			.getSingleResult();
		assertThat(readerMemberships).isEqualTo(3L);
		assertThat(this.groups.findAll()).hasSize(3);
	}

}
