package com.example.datamodel.order;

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
import com.example.datamodel.product.Product;
import com.example.datamodel.product.ProductRepository;
import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
// The security filter chain stays active here rather than being switched off, so these tests
// exercise the same authorization the real API applies. This class only talks to /api/orders.
@WithMockUser(username = "order-tester", authorities = { "order:read", "order:write" })
class OrderApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private OrderRepository orders;

	@Autowired
	private CustomerRepository customers;

	@Autowired
	private ProductRepository products;

	@Autowired
	private CategoryRepository categories;

	private Customer ada;

	private Product keyboard;

	@BeforeEach
	void seedCustomerAndProduct() {
		this.ada = this.customers.save(new Customer("Ada Lovelace", "ada@example.com", "London"));
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product product = new Product("Mechanical Keyboard", null, new BigDecimal("89.99"), 5, hardware);
		product.addSku("HW-0001");
		this.keyboard = this.products.save(product);
	}

	@Test
	void placesAnOrderSnapshottingThePriceAndTakingTheStock() throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(order(2)))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.customerId").value(this.ada.getId().intValue()))
			.andExpect(jsonPath("$.customerName").value("Ada Lovelace"))
			.andExpect(jsonPath("$.status").value("PENDING"))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.items[0].productName").value("Mechanical Keyboard"))
			.andExpect(jsonPath("$.items[0].quantity").value(2))
			.andExpect(jsonPath("$.items[0].unitPrice").value(89.99))
			.andExpect(jsonPath("$.items[0].lineTotal").value(179.98))
			.andExpect(jsonPath("$.total").value(179.98))
			.andExpect(jsonPath("$.createdAt").exists())
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/orders/" + id);
		// Two of five sold, so three are left.
		assertThat(this.products.findById(this.keyboard.getId()).orElseThrow().getQuantityInStock()).isEqualTo(3);
	}

	@Test
	void returns404WhenTheCustomerDoesNotExist() throws Exception {
		this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"customerId": 999999, "items": [{"productId": %d, "quantity": 1}]}
						""".formatted(this.keyboard.getId())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Customer 999999 not found"));
	}

	@Test
	void returns404WhenAnOrderedProductDoesNotExist() throws Exception {
		this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"customerId": %d, "items": [{"productId": 999999, "quantity": 1}]}
						""".formatted(this.ada.getId())))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Product 999999 not found"));
	}

	@Test
	void returns409WhenThereIsNotEnoughStock() throws Exception {
		this.mockMvc.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON).content(order(6)))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail")
				.value("Insufficient stock for product 'Mechanical Keyboard': requested 6, available 5"));

		// Nothing was sold and no order was left behind.
		assertThat(this.products.findById(this.keyboard.getId()).orElseThrow().getQuantityInStock()).isEqualTo(5);
		assertThat(this.orders.count()).isZero();
	}

	@Test
	void rejectsAnEmptyItemListWith400() throws Exception {
		this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"customerId": %d, "items": []}
						""".formatted(this.ada.getId())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.errors.items").exists());
	}

	@Test
	void rejectsANonPositiveQuantityWith400() throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"customerId": %d, "items": [{"productId": %d, "quantity": 0}]}
						""".formatted(this.ada.getId(), this.keyboard.getId())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andReturn();

		assertThat(result.getResponse().getContentAsString()).contains("quantity");
	}

	@Test
	void doesNotLetAClientNameItsOwnPrice() throws Exception {
		// unitPrice is not part of the request record, so a supplied value is ignored rather than
		// trusted; the line is priced from the product.
		this.mockMvc
			.perform(post("/api/orders").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"customerId": %d, "items": [{"productId": %d, "quantity": 1, "unitPrice": 0.01}]}
						""".formatted(this.ada.getId(), this.keyboard.getId())))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.items[0].unitPrice").value(89.99))
			.andExpect(jsonPath("$.total").value(89.99));
	}

	@Test
	void listsOrdersNewestFirst() throws Exception {
		place(1);
		place(2);

		this.mockMvc.perform(get("/api/orders"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			// Sorted by id descending: an order list is read as a log, not a catalogue.
			.andExpect(jsonPath("$.content[0].items[0].quantity").value(2))
			.andExpect(jsonPath("$.content[1].items[0].quantity").value(1))
			.andExpect(jsonPath("$.page.totalElements").value(2));
	}

	@Test
	void filtersOrdersByCustomerId() throws Exception {
		place(1);
		Customer grace = this.customers.save(new Customer("Grace Hopper", "grace@example.com", null));

		this.mockMvc.perform(get("/api/orders").param("customerId", String.valueOf(grace.getId())))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(0));
	}

	@Test
	void returnsOrderWithItsLines_whenIdExists() throws Exception {
		Order placed = place(2);

		this.mockMvc.perform(get("/api/orders/{id}", placed.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(placed.getId().intValue()))
			.andExpect(jsonPath("$.customerName").value("Ada Lovelace"))
			.andExpect(jsonPath("$.items.length()").value(1))
			.andExpect(jsonPath("$.total").value(179.98));
	}

	@Test
	void returns404ForUnknownOrder() throws Exception {
		this.mockMvc.perform(get("/api/orders/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.detail").value("Order 999999 not found"));
	}

	@Test
	void movesAnOrderFromPendingToPaid() throws Exception {
		Order placed = place(2);

		this.mockMvc
			.perform(put("/api/orders/{id}/status", placed.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"status": "PAID"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("PAID"));
	}

	@Test
	void givesTheStockBackWhenAnOrderIsCancelled() throws Exception {
		Order placed = place(2);
		assertThat(this.products.findById(this.keyboard.getId()).orElseThrow().getQuantityInStock()).isEqualTo(3);

		this.mockMvc
			.perform(put("/api/orders/{id}/status", placed.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"status": "CANCELLED"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.status").value("CANCELLED"));

		assertThat(this.products.findById(this.keyboard.getId()).orElseThrow().getQuantityInStock()).isEqualTo(5);
	}

	@Test
	void returns409ForAnIllegalStatusTransition() throws Exception {
		Order placed = place(1);

		this.mockMvc
			.perform(put("/api/orders/{id}/status", placed.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"status": "SHIPPED"}
						"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("An order cannot move from PENDING to SHIPPED"));
	}

	@Test
	void returns404WhenChangingTheStatusOfAnUnknownOrder() throws Exception {
		this.mockMvc
			.perform(put("/api/orders/{id}/status", 999999).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"status": "PAID"}
						"""))
			.andExpect(status().isNotFound());
	}

	@Test
	void deletesACancelledOrderAndReturns204() throws Exception {
		Order placed = place(1);
		placed.setStatus(OrderStatus.CANCELLED);
		this.orders.saveAndFlush(placed);

		this.mockMvc.perform(delete("/api/orders/{id}", placed.getId())).andExpect(status().isNoContent());

		assertThat(this.orders.findById(placed.getId())).isEmpty();
	}

	@Test
	void returns409WhenDeletingAnOrderThatIsNotCancelled() throws Exception {
		Order placed = place(1);

		this.mockMvc.perform(delete("/api/orders/{id}", placed.getId()))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.detail").value("Only a cancelled order can be deleted; order %d is PENDING"
				.formatted(placed.getId())));
	}

	@Test
	void returns404WhenDeletingUnknownOrder() throws Exception {
		this.mockMvc.perform(delete("/api/orders/{id}", 999999)).andExpect(status().isNotFound());
	}

	private Order place(int quantity) {
		Order order = new Order(this.ada);
		order.addItem(this.keyboard, quantity, this.keyboard.getPrice());
		this.keyboard.setQuantityInStock(this.keyboard.getQuantityInStock() - quantity);
		return this.orders.saveAndFlush(order);
	}

	private String order(int quantity) {
		return """
				{"customerId": %d, "items": [{"productId": %d, "quantity": %d}]}
				""".formatted(this.ada.getId(), this.keyboard.getId(), quantity);
	}

}
