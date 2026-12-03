package com.example.datamodel.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;

/**
 * Service-layer unit test: no Spring context, the repository is a mock.
 */
@ExtendWith(MockitoExtension.class)
class CustomerServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	private static final CustomerRequest REQUEST = new CustomerRequest("Ada Lovelace", "ada@example.com",
			"12 Analytical Way, London");

	@Mock
	private CustomerRepository customers;

	private CustomerService service;

	@BeforeEach
	void createService() {
		this.service = new CustomerService(this.customers);
	}

	@Test
	void shouldReturnMatchingCustomers_whenSearchTermIsGiven() {
		// Search.likePattern lower-cases and wraps the term before it reaches the repository.
		given(this.customers.search("%ada%", PAGEABLE))
			.willReturn(new PageImpl<>(List.of(customer(10L, "Ada Lovelace", "ada@example.com"))));

		Page<CustomerResponse> page = this.service.findAll(PAGEABLE, "ADA");

		assertThat(page.getContent()).singleElement().satisfies(response -> {
			assertThat(response.id()).isEqualTo(10L);
			assertThat(response.name()).isEqualTo("Ada Lovelace");
			assertThat(response.email()).isEqualTo("ada@example.com");
			assertThat(response.shippingAddress()).isEqualTo("12 Analytical Way, London");
		});
	}

	@Test
	void shouldReturnAllCustomers_whenNoSearchTermIsGiven() {
		given(this.customers.search(null, PAGEABLE))
			.willReturn(new PageImpl<>(List.of(customer(10L, "Ada Lovelace", "ada@example.com"))));

		assertThat(this.service.findAll(PAGEABLE, null).getContent()).hasSize(1);
	}

	@Test
	void shouldReturnCustomer_whenIdExists() {
		given(this.customers.findById(10L))
			.willReturn(Optional.of(customer(10L, "Ada Lovelace", "ada@example.com")));

		CustomerResponse response = this.service.findById(10L);

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.email()).isEqualTo("ada@example.com");
	}

	@Test
	void shouldThrowNotFound_whenCustomerDoesNotExist() {
		given(this.customers.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Customer 99 not found");
	}

	@Test
	void shouldCreateCustomer_whenEmailIsAvailable() {
		given(this.customers.existsByEmail("ada@example.com")).willReturn(false);
		given(this.customers.save(any(Customer.class))).willAnswer(invocation -> {
			Customer saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 10L);
			return saved;
		});

		CustomerResponse response = this.service.create(REQUEST);

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.name()).isEqualTo("Ada Lovelace");
		assertThat(response.email()).isEqualTo("ada@example.com");
		assertThat(response.shippingAddress()).isEqualTo("12 Analytical Way, London");
	}

	@Test
	void shouldThrowConflict_whenEmailAlreadyExists() {
		given(this.customers.existsByEmail("ada@example.com")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(REQUEST)).isInstanceOf(ConflictException.class)
			.hasMessage("A customer with email 'ada@example.com' already exists");

		then(this.customers).should(never()).save(any());
	}

	@Test
	void shouldUpdateCustomer_whenEmailIsAvailable() {
		given(this.customers.findById(10L))
			.willReturn(Optional.of(customer(10L, "Ada Lovelace", "ada@example.com")));
		given(this.customers.existsByEmailAndIdNot("ada@analytical.engine", 10L)).willReturn(false);

		CustomerResponse response = this.service
			.update(10L, new CustomerRequest("Ada King", "ada@analytical.engine", "Somewhere else"));

		assertThat(response.name()).isEqualTo("Ada King");
		assertThat(response.email()).isEqualTo("ada@analytical.engine");
		assertThat(response.shippingAddress()).isEqualTo("Somewhere else");
	}

	@Test
	void shouldThrowConflict_whenUpdatedEmailBelongsToAnotherCustomer() {
		given(this.customers.findById(10L))
			.willReturn(Optional.of(customer(10L, "Ada Lovelace", "ada@example.com")));
		given(this.customers.existsByEmailAndIdNot("grace@example.com", 10L)).willReturn(true);

		assertThatThrownBy(() -> this.service
			.update(10L, new CustomerRequest("Ada Lovelace", "grace@example.com", null)))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A customer with email 'grace@example.com' already exists");
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownCustomer() {
		given(this.customers.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, REQUEST)).isInstanceOf(NotFoundException.class)
			.hasMessage("Customer 99 not found");
	}

	@Test
	void shouldDeleteCustomerAndFlush_whenItExists() {
		given(this.customers.existsById(10L)).willReturn(true);

		this.service.delete(10L);

		then(this.customers).should().deleteById(10L);
		// The flush is what turns a foreign-key violation from an order into a 409 here rather
		// than a 500 at commit time, once a 204 has already been written.
		then(this.customers).should().flush();
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownCustomer() {
		given(this.customers.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Customer 99 not found");

		then(this.customers).should(never()).deleteById(anyLong());
	}

	private static Customer customer(long id, String name, String email) {
		Customer customer = new Customer(name, email, "12 Analytical Way, London");
		ReflectionTestUtils.setField(customer, "id", id);
		return customer;
	}

}
