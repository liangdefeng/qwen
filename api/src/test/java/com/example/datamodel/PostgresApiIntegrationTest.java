package com.example.datamodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;
import com.example.datamodel.customer.Customer;
import com.example.datamodel.customer.CustomerRepository;
import com.example.datamodel.group.Group;
import com.example.datamodel.group.GroupRepository;
import com.example.datamodel.order.Order;
import com.example.datamodel.order.OrderRepository;
import com.example.datamodel.order.OrderStatus;
import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;
import com.example.datamodel.product.Product;
import com.example.datamodel.product.ProductRepository;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;
import com.example.datamodel.user.User;
import com.example.datamodel.user.UserRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

/**
 * Runs the whole API against a containerized PostgreSQL instead of H2, to prove the JPA mapping,
 * identity generation and foreign-key behaviour hold on a production-class database. The rest of
 * the suite stays on H2 so it remains fast.
 *
 * <p>Skipped automatically when no container runtime is reachable, so the build still passes on a
 * machine without Podman or Docker.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
@Transactional
@WithMockUser(username = "catalogue-tester", authorities = { "category:read", "category:write", "product:read",
		"product:write", "customer:read", "customer:write", "order:read", "order:write", "user:read", "group:read" })
@EnabledIf(value = "isContainerRuntimeAvailable", disabledReason = "no container runtime reachable")
class PostgresApiIntegrationTest {

	// Pinned explicitly: the library's DEFAULT_TAG is postgres 9.6.12.
	@Container
	@ServiceConnection
	static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private DataSource dataSource;

	@Autowired
	private CategoryRepository categories;

	@Autowired
	private ProductRepository products;

	@Autowired
	private CustomerRepository customers;

	@Autowired
	private OrderRepository orders;

	@Autowired
	private PermissionRepository permissions;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private UserRepository users;

	@Autowired
	private GroupRepository groups;

	@Autowired
	private PasswordEncoder passwordEncoder;

	@Autowired
	private UserDetailsService userDetailsService;

	@Autowired
	private EntityManager entityManager;

	static boolean isContainerRuntimeAvailable() {
		return DockerClientFactory.instance().isDockerAvailable();
	}

	// Vaadin's Spring integration installs a JVM-global SecurityContextHolderStrategy that resolves
	// the context from the current Vaadin UI. Under this stateless chain it leaves the thread-local
	// cleared once a request finishes, so the class-level @WithMockUser survives only the first
	// dispatch. A test issuing several requests must re-establish the context on each one.
	private static RequestPostProcessor tester() {
		return user("catalogue-tester")
			.authorities(Stream
				.of("category:read", "category:write", "product:read", "product:write", "user:read", "group:read")
				.map(SimpleGrantedAuthority::new)
				.toArray(GrantedAuthority[]::new));
	}

	@Test
	void shouldConnectToTheContainerizedDatabase_whenServiceConnectionIsUsed() throws Exception {
		// Guards against this tier silently falling back to H2.
		try (Connection connection = this.dataSource.getConnection()) {
			DatabaseMetaData metaData = connection.getMetaData();
			assertThat(metaData.getDatabaseProductName()).isEqualTo("PostgreSQL");
			assertThat(metaData.getURL()).startsWith("jdbc:postgresql://");
		}
	}

	@Test
	void shouldCreateCategoryAndGenerateAnIdentity_whenRunningOnPostgres() throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/categories").with(tester()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Hardware", "description": "Physical devices"}
						"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("Hardware"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/categories/" + id);

		this.mockMvc.perform(get("/api/categories/{id}", id).with(tester()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(id))
			.andExpect(jsonPath("$.description").value("Physical devices"));
	}

	@Test
	void shouldPersistProductWithItsCategory_whenRunningOnPostgres() throws Exception {
		Category hardware = this.categories.save(new Category("Hardware", null));

		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"skus": ["HW-0001", "HW-0001-B"], "name": "Mechanical Keyboard",
						 "description": "Tenkeyless", "price": 89.99, "quantityInStock": 42, "categoryId": %d}
						""".formatted(hardware.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.skus.length()").value(2))
			.andExpect(jsonPath("$.skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.skus[1]").value("HW-0001-B"))
			.andExpect(jsonPath("$.price").value(89.99))
			.andExpect(jsonPath("$.quantityInStock").value(42))
			.andExpect(jsonPath("$.categoryId").value(hardware.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Hardware"))
			.andExpect(jsonPath("$.createdAt").exists());
	}

	@Test
	void shouldPersistAnOrderWithItsLinesAndSnapshotPrices_whenRunningOnPostgres() throws Exception {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product keyboard = new Product("Mechanical Keyboard", null, new BigDecimal("89.99"), 5, hardware);
		keyboard.addSku("HW-0001");
		this.products.save(keyboard);
		Customer ada = this.customers.save(new Customer("Ada Lovelace", "ada@example.com", "London"));

		this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"customerId": %d, "items": [{"productId": %d, "quantity": 2}]}
						""".formatted(ada.getId(), keyboard.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.total").value(179.98));

		// Round-trip the whole graph - orders -> order_items -> products -> categories - plus the
		// @Enumerated(STRING) status column, which is the part most likely to be dialect-sensitive.
		// Cleared first so this genuinely reads back from PostgreSQL rather than from the
		// persistence context the request just populated.
		this.entityManager.flush();
		this.entityManager.clear();

		Order reloaded = this.orders.findAll().iterator().next();
		assertThat(reloaded.getStatus()).isEqualTo(OrderStatus.PENDING);
		assertThat(reloaded.getCustomer().getEmail()).isEqualTo("ada@example.com");
		assertThat(reloaded.getItems()).singleElement().satisfies(item -> {
			assertThat(item.getProduct().getName()).isEqualTo("Mechanical Keyboard");
			assertThat(item.getQuantity()).isEqualTo(2);
			assertThat(item.getUnitPrice()).isEqualByComparingTo("89.99");
			assertThat(item.lineTotal()).isEqualByComparingTo("179.98");
		});
		// Placing the order took two of the five; the decrement has to survive the round-trip.
		assertThat(this.products.findById(keyboard.getId()).orElseThrow().getQuantityInStock()).isEqualTo(3);
	}

	@Test
	void shouldRejectDeletingCategoryThatStillHasProducts_whenRunningOnPostgres() throws Exception {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product keyboard = new Product("Keyboard", null, new BigDecimal("89.99"), 42, hardware);
		keyboard.addSku("HW-0001");
		this.products.save(keyboard);

		// Issue the delete against the database rather than against entities this test still holds,
		// so PostgreSQL's foreign key constraint is what rejects it.
		this.entityManager.flush();
		this.entityManager.clear();

		this.mockMvc.perform(delete("/api/categories/{id}", hardware.getId()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));

		// No "category still exists" query here, unlike the H2 version of this test. PostgreSQL
		// aborts the whole transaction once a statement fails ("current transaction is aborted,
		// commands ignored until end of transaction block"), so any further query in this test's
		// transaction is rejected. The abort itself is what guarantees the row was not deleted.
	}

	@Test
	void shouldReturnAPagedModel_whenListingProductsOnPostgres() throws Exception {
		Category hardware = this.categories.save(new Category("Hardware", null));
		// Two SKUs each, deliberately: this is the join-multiplier case. If skus were fetched in
		// the paged query's @EntityGraph, the limit would be applied to the joined rows and a page
		// of one would come back holding part of a product rather than one whole product.
		Product keyboard = new Product("Keyboard", null, new BigDecimal("89.99"), 42, hardware);
		keyboard.addSku("HW-0001");
		keyboard.addSku("HW-0001-B");
		Product monitor = new Product("Monitor", null, new BigDecimal("429.00"), 15, hardware);
		monitor.addSku("HW-0002");
		monitor.addSku("HW-0002-B");
		this.products.save(keyboard);
		this.products.save(monitor);

		this.mockMvc.perform(get("/api/products").param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].skus.length()").value(2))
			.andExpect(jsonPath("$.content[0].skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.page.size").value(1))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(2))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void shouldRoundTripTheAccessControlGraph_whenRunningOnPostgres() throws Exception {
		Permission read = this.permissions.save(new Permission("product:read", null));
		Role editor = new Role("CATALOGUE_EDITOR", null);
		editor.getPermissions().add(read);
		this.roles.save(editor);
		User saved = new User("editor", this.passwordEncoder.encode("editor-password"), true);
		saved.getRoles().add(editor);
		this.users.save(saved);

		// The same role placed in two groups, so group_roles is exercised in both directions of the
		// many-to-many: a group holding roles, and a role held by several groups.
		Group team = new Group("CATALOGUE_TEAM", null);
		team.getRoles().add(editor);
		this.groups.save(team);
		Group backup = new Group("CATALOGUE_BACKUP", null);
		backup.getRoles().add(editor);
		this.groups.save(backup);

		// Drop everything from the persistence context so the reads below hit PostgreSQL, rather
		// than answering from entities this test still holds.
		this.entityManager.flush();
		this.entityManager.clear();

		// All three many-to-many join tables are generated DDL, not hand-written, so this is the
		// check that they were generated correctly for PostgreSQL as well as for H2.
		this.mockMvc.perform(get("/api/users/{id}", saved.getId()).with(tester()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("editor"))
			.andExpect(jsonPath("$.enabled").value(true))
			.andExpect(jsonPath("$.roles[0]").value("CATALOGUE_EDITOR"));

		this.mockMvc.perform(get("/api/groups/{id}", team.getId()).with(tester()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.name").value("CATALOGUE_TEAM"))
			.andExpect(jsonPath("$.roles[0]").value("CATALOGUE_EDITOR"));

		Long memberships = this.entityManager
			.createQuery("select count(g) from Group g join g.roles r where r.id = :roleId", Long.class)
			.setParameter("roleId", editor.getId())
			.getSingleResult();
		assertThat(memberships).isEqualTo(2L);

		// The authentication path uses a deeper entity graph (roles plus each role's permissions).
		UserDetails details = this.userDetailsService.loadUserByUsername("editor");
		assertThat(details.getAuthorities()).extracting(GrantedAuthority::getAuthority)
			.containsExactly("ROLE_CATALOGUE_EDITOR", "product:read");
		assertThat(this.passwordEncoder.matches("editor-password", details.getPassword())).isTrue();
	}

}
