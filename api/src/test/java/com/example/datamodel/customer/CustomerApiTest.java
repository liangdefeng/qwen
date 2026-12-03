package com.example.datamodel.customer;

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

import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
// The security filter chain stays active here rather than being switched off, so these tests
// exercise the same authorization the real API applies. This class only talks to /api/customers.
@WithMockUser(username = "catalogue-tester", authorities = { "customer:read", "customer:write" })
class CustomerApiTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private CustomerRepository customers;

	@Test
	void createsCustomerAndReturns201WithLocation() throws Exception {
		MvcResult result = this.mockMvc
			.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Ada Lovelace", "email": "ada@example.com",
						 "shippingAddress": "12 Analytical Way, London"}
						"""))
			.andExpect(status().isCreated())
			.andExpect(jsonPath("$.id").isNumber())
			.andExpect(jsonPath("$.name").value("Ada Lovelace"))
			.andExpect(jsonPath("$.email").value("ada@example.com"))
			.andExpect(jsonPath("$.shippingAddress").value("12 Analytical Way, London"))
			.andReturn();

		Object id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		assertThat(result.getResponse().getHeader("Location")).endsWith("/api/customers/" + id);
	}

	@Test
	void listsCustomersAsAPagedModel() throws Exception {
		this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));
		this.customers.save(new Customer("Grace Hopper", "grace@example.com", null));
		this.customers.save(new Customer("Alan Turing", "alan@example.com", null));

		this.mockMvc.perform(get("/api/customers").param("page", "0").param("size", "2"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.content.length()").value(2))
			.andExpect(jsonPath("$.content[0].name").value("Ada Lovelace"))
			.andExpect(jsonPath("$.content[1].name").value("Alan Turing"))
			.andExpect(jsonPath("$.page.size").value(2))
			.andExpect(jsonPath("$.page.number").value(0))
			.andExpect(jsonPath("$.page.totalElements").value(3))
			.andExpect(jsonPath("$.page.totalPages").value(2));
	}

	@Test
	void returnsCustomer_whenIdExists() throws Exception {
		Customer saved = this.customers.save(new Customer("Ada Lovelace", "ada@example.com", "London"));

		this.mockMvc.perform(get("/api/customers/{id}", saved.getId()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("Ada Lovelace"))
			.andExpect(jsonPath("$.email").value("ada@example.com"))
			.andExpect(jsonPath("$.shippingAddress").value("London"));
	}

	@Test
	void returns404ProblemDetailForUnknownCustomer() throws Exception {
		this.mockMvc.perform(get("/api/customers/{id}", 999999))
			.andExpect(status().isNotFound())
			.andExpect(jsonPath("$.status").value(404))
			.andExpect(jsonPath("$.detail").value("Customer 999999 not found"));
	}

	@Test
	void rejectsAMalformedEmailWith400AndFieldErrors() throws Exception {
		this.mockMvc
			.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Ada Lovelace", "email": "not-an-email"}
						"""))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.status").value(400))
			.andExpect(jsonPath("$.errors.email").exists());
	}

	@Test
	void returns409WhenEmailAlreadyExists() throws Exception {
		this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));

		this.mockMvc
			.perform(post("/api/customers").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Someone Else", "email": "ada@example.com"}
						"""))
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.status").value(409))
			.andExpect(jsonPath("$.detail").value("A customer with email 'ada@example.com' already exists"));
	}

	@Test
	void updatesCustomerInPlace() throws Exception {
		Customer saved = this.customers.save(new Customer("Ada Lovelace", "ada@example.com", "before"));

		this.mockMvc
			.perform(put("/api/customers/{id}", saved.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Ada King", "email": "ada@analytical.engine", "shippingAddress": "after"}
						"""))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.id").value(saved.getId().intValue()))
			.andExpect(jsonPath("$.name").value("Ada King"))
			.andExpect(jsonPath("$.email").value("ada@analytical.engine"))
			.andExpect(jsonPath("$.shippingAddress").value("after"));
	}

	@Test
	void rejectsUpdateThatCollidesWithAnotherCustomerEmail() throws Exception {
		this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));
		Customer grace = this.customers.save(new Customer("Grace Hopper", "grace@example.com", null));

		this.mockMvc
			.perform(put("/api/customers/{id}", grace.getId()).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Grace Hopper", "email": "ada@example.com"}
						"""))
			.andExpect(status().isConflict());
	}

	@Test
	void returns404WhenUpdatingUnknownCustomer() throws Exception {
		this.mockMvc
			.perform(put("/api/customers/{id}", 999999).contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name": "Nobody", "email": "nobody@example.com"}
						"""))
			.andExpect(status().isNotFound());
	}

	@Test
	void deletesCustomerAndReturns204() throws Exception {
		Customer saved = this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));

		this.mockMvc.perform(delete("/api/customers/{id}", saved.getId())).andExpect(status().isNoContent());

		assertThat(this.customers.findById(saved.getId())).isEmpty();
	}

	@Test
	void returns404WhenDeletingUnknownCustomer() throws Exception {
		this.mockMvc.perform(delete("/api/customers/{id}", 999999)).andExpect(status().isNotFound());
	}

	@Test
	void filtersCustomersByNameIgnoringCase() throws Exception {
		this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));
		this.customers.save(new Customer("Grace Hopper", "grace@example.com", null));
		this.customers.save(new Customer("Alan Turing", "alan@example.com", null));

		this.mockMvc.perform(get("/api/customers").param("search", "A"))
			.andExpect(status().isOk())
			// All three match: two on the name, and every seeded address matches on the domain.
			.andExpect(jsonPath("$.page.totalElements").value(3));
	}

	@Test
	void filtersCustomersByEmailAsWellAsName() throws Exception {
		this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));
		this.customers.save(new Customer("Grace Hopper", "grace@navy.mil", null));

		this.mockMvc.perform(get("/api/customers").param("search", "navy.mil"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(1))
			.andExpect(jsonPath("$.content[0].name").value("Grace Hopper"));
	}

	@Test
	void returnsEverything_whenTheSearchParameterIsAbsent() throws Exception {
		this.customers.save(new Customer("Ada Lovelace", "ada@example.com", null));
		this.customers.save(new Customer("Grace Hopper", "grace@example.com", null));

		this.mockMvc.perform(get("/api/customers"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.page.totalElements").value(2));
	}

}
