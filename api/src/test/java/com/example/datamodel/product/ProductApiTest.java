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
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;
import com.example.datamodel.customer.Customer;
import com.example.datamodel.customer.CustomerRepository;
import com.example.datamodel.order.Order;
import com.example.datamodel.order.OrderRepository;

import jakarta.persistence.EntityManager;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
// The security filter chain stays active here rather than being switched off, so these tests
// exercise the same authorization the real API applies. This class only issues requests against
// /api/products; it seeds orders through the repository rather than through HTTP, so it needs no
// order permission.
@WithMockUser(username = "catalogue-tester", authorities = { "product:read", "product:write" })
class ProductApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private ProductRepository products;

	@Autowired
	private ProductSkuRepository skus;

	@Autowired
	private CategoryRepository categories;

	@Autowired
	private CustomerRepository customers;

	@Autowired
	private OrderRepository orders;

	@Autowired
	private EntityManager entityManager;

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
				.content(request("""
						"HW-0001"
						""", this.hardware.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.skus.length()").value(1))
			.andExpect(jsonPath("$.skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.name").value("Mechanical Keyboard"))
			.andExpect(jsonPath("$.price").value(89.99))
			.andExpect(jsonPath("$.quantityInStock").value(42))
			.andExpect(jsonPath("$.categoryId").value(this.hardware.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Hardware"))
			.andExpect(jsonPath("$.createdAt").exists())
			.andExpect(jsonPath("$.updatedAt").exists());
	}

	@Test
	void createsProductWithSeveralSkusAndReturnsThemSorted() throws Exception {
		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("""
						"HW-0001-B", "HW-0001"
						""", this.hardware.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.skus.length()").value(2))
			// Sorted, because the entity holds a Set whose iteration order is not contractual.
			.andExpect(jsonPath("$.skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.skus[1]").value("HW-0001-B"));
	}

	@Test
	void rejectsAnEmptySkuListWith400() throws Exception {
		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("", this.hardware.getId())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.skus").exists());
	}

	@Test
	void rejectsABlankSkuInsideTheListWith400() throws Exception {
		// The offending element is reported under the key "skus[1]", not "skus": a container-element
		// violation carries its index in the property path.
		MvcResult result = this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("""
						"HW-0001", "  "
						""", this.hardware.getId())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors").isMap())
			.andReturn();

		assertThat(result.getResponse().getContentAsString()).contains("skus[1]");
	}

	@Test
	void returns404WhenCategoryDoesNotExist() throws Exception {
		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("""
						"HW-0001"
						""", 999999L)))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Category 999999 not found"));
	}

	@Test
	void rejectsNegativePriceWith400AndFieldErrors() throws Exception {
		String body = """
				{"skus": ["HW-0001"], "name": "Mechanical Keyboard", "price": -5,
				 "quantityInStock": 42, "categoryId": %d}
				""".formatted(this.hardware.getId());

		this.mockMvc.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.price").exists());
	}

	@Test
	void returns409WhenSkuAlreadyExists() throws Exception {
		save("Existing", this.hardware, "HW-0001");

		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("""
						"HW-0001"
						""", this.hardware.getId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail").value("A product with SKU 'HW-0001' already exists"));
	}

	@Test
	void returns409WhenTheSameSkuIsSentTwiceInOneRequest() throws Exception {
		this.mockMvc
			.perform(post("/api/products").contentType(MediaType.APPLICATION_JSON)
				.content(request("""
						"HW-0001", "HW-0001"
						""", this.hardware.getId())))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("A product with SKU 'HW-0001' already exists"));
	}

	@Test
	void listsAllProductsSortedByName() throws Exception {
		save("Monitor", this.hardware, "HW-0002");
		save("Keyboard", this.hardware, "HW-0001");

		this.mockMvc.perform(get("/api/products"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			.andExpect(jsonPath("$.content[0].skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.content[1].skus[0]").value("HW-0002"))
			.andExpect(jsonPath("$.page.totalElements").value(2));
	}

	@Test
	void filtersProductsByCategoryId() throws Exception {
		save("Keyboard", this.hardware, "HW-0001");
		save("IDE Licence", this.software, "SW-0001");

		this.mockMvc.perform(get("/api/products").param("categoryId", String.valueOf(this.software.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(1))
			.andExpect(jsonPath("$.content[0].skus[0]").value("SW-0001"))
			.andExpect(jsonPath("$.content[0].categoryName").value("Software"))
			.andExpect(jsonPath("$.page.totalElements").value(1));
	}

	@Test
	void updatesProductAndMovesItToAnotherCategory() throws Exception {
		Product saved = save("Keyboard", this.hardware, "HW-0001");

		String body = """
				{"skus": ["HW-0001", "HW-0001-EU"], "name": "Mechanical Keyboard", "description": "Revised",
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
			.andExpect(jsonPath("$.skus.length()").value(2))
			.andExpect(jsonPath("$.skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.skus[1]").value("HW-0001-EU"))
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
		Product saved = save("Keyboard", this.hardware, "HW-0001");

		this.mockMvc.perform(get("/api/products/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.skus[0]").value("HW-0001"))
			.andExpect(jsonPath("$.categoryId").value(this.hardware.getId().intValue()))
			.andExpect(jsonPath("$.categoryName").value("Hardware"));
	}

	@Test
	void deletesProductAndItsSkusAndReturns204() throws Exception {
		Product saved = save("Keyboard", this.hardware, "HW-0001", "HW-0001-B");

		this.mockMvc.perform(delete("/api/products/{id}", saved.getId())).andExpect(status().isNoContent());

		this.products.flush();
		assertThat(this.products.findById(saved.getId())).isEmpty();
		// orphanRemoval has to take the child rows with it, or the unique code is stranded.
		assertThat(this.skus.findAll()).isEmpty();
	}

	@Test
	void refusesToDeleteAProductThatAnOrderStillReferences() throws Exception {
		Product saved = save("Keyboard", this.hardware, "HW-0001");
		Customer ada = this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));
		Order order = new Order(ada);
		order.addItem(saved, 1, saved.getPrice());
		this.orders.save(order);

		// Issue the delete against the database rather than against entities this test still holds,
		// so the foreign key from order_items is what rejects it.
		this.entityManager.flush();
		this.entityManager.clear();

		this.mockMvc.perform(delete("/api/products/{id}", saved.getId()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409));

		// The rejected delete leaves a pending removal in the persistence context this test shares
		// with the request; clearing it stops the next query from re-running that failed statement.
		this.entityManager.clear();

		assertThat(this.products.existsById(saved.getId())).isTrue();
	}

	private Product save(String name, Category category, String... skuCodes) {
		Product product = new Product(name, null, new BigDecimal("89.99"), 42, category);
		for (String code : skuCodes) {
			product.addSku(code);
		}
		return this.products.save(product);
	}

	/** Renders the request body, with {@code skuList} spliced in as the contents of `skus`. */
	private static String request(String skuList, Long categoryId) {
		return """
				{"skus": [%s], "name": "Mechanical Keyboard", "description": "Tenkeyless",
				 "price": 89.99, "quantityInStock": 42, "categoryId": %d}
				""".formatted(skuList.strip(), categoryId);
	}

}
