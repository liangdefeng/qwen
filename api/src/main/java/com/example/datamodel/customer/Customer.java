package com.example.datamodel.customer;

import com.example.datamodel.persistence.AbstractEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * The party an order is placed for. Deliberately separate from {@code User}: a user is an
 * authentication principal carrying roles, permissions and a BCrypt hash, whereas a customer is
 * domain data with a delivery address. Conflating them would put customer records behind
 * {@code user:read} and give every customer a login.
 *
 * <p>No inverse collection of orders, so the {@code customer} package stays a leaf and
 * {@code order} can depend on it without creating a cycle.
 */
@Entity
@Table(name = "customers")
public class Customer extends AbstractEntity {

	@Column(nullable = false, length = 200)
	private String name;

	// The natural key. Two customers may share a name; they may not share an email address.
	@Column(nullable = false, length = 255, unique = true)
	private String email;

	@Column(length = 500)
	private String shippingAddress;

	protected Customer() {
	}

	public Customer(String name, String email, String shippingAddress) {
		this.name = name;
		this.email = email;
		this.shippingAddress = shippingAddress;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getEmail() {
		return this.email;
	}

	public void setEmail(String email) {
		this.email = email;
	}

	public String getShippingAddress() {
		return this.shippingAddress;
	}

	public void setShippingAddress(String shippingAddress) {
		this.shippingAddress = shippingAddress;
	}

}
