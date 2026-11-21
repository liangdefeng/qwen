package com.example.datamodel.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
// The security filter chain stays active here rather than being switched off, so these tests
// exercise the same authorization the real API applies. This class only talks to /api/products.
@WithMockUser(username = "catalogue-tester", authorities = { "product:read", "product:write" })
class ProductApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private CategoryRepository categories;

	private Category hardware;

	private Category software;

	@BeforeEach
	void createCategories() {
		this.hardware = this.categories.save(new Category("Hardware", null));
		this.software = this.categories.save(new Category("Software", null));
	}

	@Test
	void createsProductUnderCategory() throws Exception {
		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("HW-0001", this.hardware.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.sku").value("HW-0001"))
			.andExpect(jsonPath("$.name").value("Mechanical Keyboard"))
			.andExpect(jsonPath("$.price").value(89.99))
			.andExpect(jsonPath("$.quantityInStock").value(42))
			.andExpect(jsonPath("$.categoryId").value(this.hardware.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Hardware"))
			.andExpect(jsonPath("$.createdAt").exists())
			.andExpect(jsonPath("$.updatedAt").exists());
	}

	@Test
	void returns404WhenCategoryDoesNotExist() throws Exception {
		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(request("HW-0001", 999999L)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Category 999999 not found"));
	}

	@Test
	void rejectsNegativePriceWith400AndFieldErrors() throws Exception {
		String body = """
				{"sku": "HW-0001", "name": "Mechanical Keyboard", "price": -5,
				 "quantityInStock": 42, "categoryId": %d}
				""".formatted(this.hardware.getId());

		this.mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.price").exists());
	}

	@Test
	void returns409WhenSkuAlreadyExists() throws Exception {
		this.products.save(new Product("HW-0001", "Existing", null, new BigDecimal("10.00"), 1, this.hardware));

		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("HW-0001", this.hardware.getId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));
	}

	@Test
	void listsAllProductsSortedByName() throws Exception {
		this.products.save(new Product("HW-0002", "Monitor", null, new BigDecimal("429.00"), 15, this.hardware));
		this.products.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, this.hardware));

		this.mockMvc.perform(get("/api/products"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			.andExpect(jsonPath("$.content[0].sku").value("HW-0001"))
			.andExpect(jsonPath("$.content[1].sku").value("HW-0002"))
			.andExpect(jsonPath("$.page.totalElements").value(2));
	}

	@Test
	void filtersProductsByCategoryId() throws Exception {
		this.products.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, this.hardware));
		this.products.save(new Product("SW-0001", "IDE Licence", null, new BigDecimal("149.00"), 500, this.software));

		this.mockMvc.perform(get("/api/products").param("categoryId", String.valueOf(this.software.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].sku").value("SW-0001"))
			.andExpect(jsonPath("$.content[0].categoryName").value("Software"))
			.andExpect(jsonPath("$.page.totalElements").value(1));
	}

	@Test
	void updatesProductAndMovesItToAnotherCategory() throws Exception {
		Product saved = this.products
			.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, this.hardware));

		String body = """
				{"sku": "HW-0001", "name": "Mechanical Keyboard", "description": "Revised",
				 "price": 79.99, "quantityInStock": 40, "categoryId": %d}
				""".formatted(this.software.getId());

		this.mockMvc.perform(put("/api/products/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
			.content(body))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("Mechanical Keyboard"))
			.andExpect(jsonPath("$.description").value("Revised"))
			.andExpect(jsonPath("$.price").value(79.99))
			.andExpect(jsonPath("$.quantityInStock").value(40))
			.andExpect(jsonPath("$.categoryId").value(this.software.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Software"));
	}

	@Test
	void returns404ForUnknownProduct() throws Exception {
		this.mockMvc.perform(get("/api/products/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Product 999999 not found"));
	}

	@Test
	void returnsProductWithFlattenedCategory_whenIdExists() throws Exception {
		Product saved = this.products
			.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, this.hardware));

		this.mockMvc.perform(get("/api/products/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.sku").value("HW-0001"))
			.andExpect(jsonPath("$.categoryId").value(this.hardware.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Hardware"));
	}

	@Test
	void deletesProductAndReturns204() throws Exception {
		Product saved = this.products
			.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, this.hardware));

		this.mockMvc.perform(delete("/api/products/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.products.findById(saved.getId())).isEmpty();
	}

	private static String request(String sku, Long categoryId) {
		return """
				{"sku": "%s", "name": "Mechanical Keyboard", "description": "Tenkeyless",
				 "price": 89.99, "quantityInStock": 42, "categoryId": %d}
				""".formatted(sku, categoryId);
	}

}
