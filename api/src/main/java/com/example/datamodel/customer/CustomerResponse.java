package com.example.datamodel.customer;

/**
 * Response body for a customer. A record mapped from the entity so that persistence state is never
 * serialized directly.
 */
public record CustomerResponse(Long id, String name, String email, String shippingAddress) {

	static CustomerResponse from(Customer customer) {
		return new CustomerResponse(customer.getId(), customer.getName(), customer.getEmail(),
				customer.getShippingAddress());
	}

}
