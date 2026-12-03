package com.example.datamodel.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.api.Search;

@Service
public class CustomerService {

	private final CustomerRepository customers;

	public CustomerService(CustomerRepository customers) {
		this.customers = customers;
	}

	@Transactional(readOnly = true)
	public Page<CustomerResponse> findAll(Pageable pageable, String search) {
		return this.customers.search(Search.likePattern(search), pageable).map(CustomerResponse::from);
	}

	@Transactional(readOnly = true)
	public CustomerResponse findById(Long id) {
		return this.customers.findById(id).map(CustomerResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public CustomerResponse create(CustomerRequest request) {
		if (this.customers.existsByEmail(request.email())) {
			throw emailTaken(request.email());
		}
		Customer saved = this.customers.save(new Customer(request.name(), request.email(), request.shippingAddress()));
		return CustomerResponse.from(saved);
	}

	@Transactional
	public CustomerResponse update(Long id, CustomerRequest request) {
		Customer customer = this.customers.findById(id).orElseThrow(() -> notFound(id));
		if (this.customers.existsByEmailAndIdNot(request.email(), id)) {
			throw emailTaken(request.email());
		}
		customer.setName(request.name());
		customer.setEmail(request.email());
		customer.setShippingAddress(request.shippingAddress());
		return CustomerResponse.from(customer);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.customers.existsById(id)) {
			throw notFound(id);
		}
		this.customers.deleteById(id);
		// Flush inside the transaction so a foreign-key violation from orders still referencing
		// this customer is raised here and answered with 409, rather than at commit time once a
		// 204 has already been written to the response.
		this.customers.flush();
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Customer", id);
	}

	private static ConflictException emailTaken(String email) {
		return new ConflictException("A customer with email '%s' already exists".formatted(email));
	}

}
