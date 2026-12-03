package com.example.datamodel.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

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

import com.example.datamodel.product.Product;
import com.example.datamodel.product.ProductRepository;
import com.jayway.jsonpath.JsonPath;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
// The security filter chain stays active here rather than being switched off, so these tests
// exercise the same authorization the real API applies. This class only talks to /api/categories.
@WithMockUser(username = "catalogue-tester", authorities = { "category:read", "category:write" })
class CategoryApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CategoryRepository categories;

	@Autowired
	private ProductRepository products;

	@Autowired
	private EntityManager entityManager;

	@Test
	void createsCategoryAndReturns201WithLocation() throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Hardware", "description": "Physical devices"}
						"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("Hardware"))
			.andExpect(jsonPath("$.description").value("Physical devices"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/categories/" + id);
	}

	@Test
	void listsCategoriesAsAPagedModel() throws Exception {
		this.categories.save(new Category("Hardware", null));
		this.categories.save(new Category("Software", null));
		this.categories.save(new Category("Accessories", null));

		this.mockMvc.perform(get("/api/categories").param("page", "0").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			.andExpect(jsonPath("$.content[0].name").value("Accessories"))
			.andExpect(jsonPath("$.content[1].name").value("Hardware"))
			.andExpect(jsonPath("$.page.size").value(2))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returns404ProblemDetailForUnknownCategory() throws Exception {
		this.mockMvc.perform(get("/api/categories/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Category 999999 not found"));
	}

	@Test
	void rejectsBlankNameWith400AndFieldErrors() throws Exception {
		this.mockMvc
			.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "   ", "description": "missing a name"}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.name").exists());
	}

	@Test
	void returns409WhenNameAlreadyExists() throws Exception {
		this.categories.save(new Category("Hardware", null));

		this.mockMvc
			.perform(post("/api/categories").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Hardware", "description": "a duplicate"}
						"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void updatesCategoryInPlace() throws Exception {
		Category saved = this.categories.save(new Category("Hardware", "before"));

		this.mockMvc
			.perform(put("/api/categories/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Hardware and Peripherals", "description": "after"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("Hardware and Peripherals"))
			.andExpect(jsonPath("$.description").value("after"));
	}

	@Test
	void rejectsUpdateThatCollidesWithAnotherCategoryName() throws Exception {
		this.categories.save(new Category("Hardware", null));
		Category software = this.categories.save(new Category("Software", null));

		this.mockMvc
			.perform(put("/api/categories/{id}", software.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Hardware", "description": "collides"}
						"""))
			.andExpect(status().isConflict());
	}

	@Test
	void deletesCategoryAndReturns204() throws Exception {
		Category saved = this.categories.save(new Category("Hardware", null));

		this.mockMvc.perform(delete("/api/categories/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.categories.findById(saved.getId())).isEmpty();
	}

	@Test
	void returns404WhenDeletingUnknownCategory() throws Exception {
		this.mockMvc.perform(delete("/api/categories/{id}", 999999)).andExpect(status().isNotFound());
	}

	@Test
	void returnsCategory_whenIdExists() throws Exception {
		Category saved = this.categories.save(new Category("Hardware", "Devices"));

		this.mockMvc.perform(get("/api/categories/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("Hardware"))
			.andExpect(jsonPath("$.description").value("Devices"));
	}

	@Test
	void filtersCategoriesBySearchTermIgnoringCase() throws Exception {
		this.categories.save(new Category("Hardware", null));
		this.categories.save(new Category("Software", null));
		this.categories.save(new Category("Peripherals", null));

		this.mockMvc.perform(get("/api/categories").param("search", "WARE"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(2))
			.andExpect(jsonPath("$.content[0].name").value("Hardware"))
			.andExpect(jsonPath("$.content[1].name").value("Software"));
	}

	@Test
	void returnsEverything_whenTheSearchParameterIsAbsent() throws Exception {
		this.categories.save(new Category("Hardware", null));
		this.categories.save(new Category("Software", null));

		this.mockMvc.perform(get("/api/categories"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(2));
	}

	@Test
	void refusesToDeleteCategoryThatStillHasProducts() throws Exception {
		Category saved = this.categories.save(new Category("Hardware", null));
		Product keyboard = new Product("Keyboard", null, new BigDecimal("89.99"), 42, saved);
		keyboard.addSku("HW-0001");
		this.products.save(keyboard);

		// Empty the persistence context so the delete is issued against the database, the way
		// a separate HTTP request would. Leaving the product managed here would make Hibernate
		// fail its pre-flush transience check instead of the foreign key constraint.
		this.entityManager.flush();
		this.entityManager.clear();

		this.mockMvc.perform(delete("/api/categories/{id}", saved.getId()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));

		// The rejected delete leaves a pending removal in the persistence context this test
		// shares with the request; clearing it stops the next query from re-running that
		// already-failed statement.
		this.entityManager.clear();

		assertThat(this.categories.existsById(saved.getId())).isTrue();
	}

}
