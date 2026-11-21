package com.example.datamodel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;
import com.example.datamodel.product.Product;
import com.example.datamodel.product.ProductRepository;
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
	private EntityManager entityManager;

	static boolean isContainerRuntimeAvailable() {
		return DockerClientFactory.instance().isDockerAvailable();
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
			.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Hardware", "description": "Physical devices"}
						"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("Hardware"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/categories/" + id);

		this.mockMvc.perform(get("/api/categories/{id}", id))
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
						{"sku": "HW-0001", "name": "Mechanical Keyboard", "description": "Tenkeyless",
						 "price": 89.99, "quantityInStock": 42, "categoryId": %d}
						""".formatted(hardware.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.sku").value("HW-0001"))
			.andExpect(jsonPath("$.price").value(89.99))
			.andExpect(jsonPath("$.quantityInStock").value(42))
			.andExpect(jsonPath("$.categoryId").value(hardware.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Hardware"))
			.andExpect(jsonPath("$.createdAt").exists());
	}

	@Test
	void shouldRejectDeletingCategoryThatStillHasProducts_whenRunningOnPostgres() throws Exception {
		Category hardware = this.categories.save(new Category("Hardware", null));
		this.products.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));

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
		this.products.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));
		this.products.save(new Product("HW-0002", "Monitor", null, new BigDecimal("429.00"), 15, hardware));

		this.mockMvc.perform(get("/api/products").param("size", "1"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].sku").value("HW-0001"))
			.andExpect(jsonPath("$.page.size").value(1))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(2))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

}
