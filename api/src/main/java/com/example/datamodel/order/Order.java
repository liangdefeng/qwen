package com.example.datamodel.order;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

import org.hibernate.annotations.BatchSize;

import com.example.datamodel.customer.Customer;
import com.example.datamodel.persistence.AbstractAuditedEntity;
import com.example.datamodel.product.Product;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

/**
 * A customer's order. The inherited {@code createdAt} doubles as the time the order was placed:
 * it is set by {@code @PrePersist}, which is exactly when an order comes into being, so there is no
 * separate column to keep in step with it.
 *
 * <p>The table is {@code orders} because {@code order} is reserved in SQL.
 */
@Entity
@Table(name = "orders")
public class Order extends AbstractAuditedEntity {

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "customer_id", nullable = false)
	private Customer customer;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private OrderStatus status;

	// Same reasoning as Product.skus: a to-many must not be fetched in a paged query's
	// @EntityGraph, or Hibernate applies the row limit after the join and hands back short pages.
	@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
	@BatchSize(size = 100)
	private Set<OrderItem> items = new LinkedHashSet<>();

	protected Order() {
	}

	/** Every order starts {@code PENDING}; a caller does not get to choose the initial state. */
	public Order(Customer customer) {
		this.customer = customer;
		this.status = OrderStatus.PENDING;
	}

	/**
	 * Adds a line, setting the back-reference the {@code mappedBy} side requires. The price is
	 * passed in by the caller rather than read from the product here, so that snapshotting it stays
	 * a visible decision in the service rather than something this entity does silently.
	 */
	public void addItem(Product product, int quantity, BigDecimal unitPrice) {
		OrderItem item = new OrderItem(product, quantity, unitPrice);
		item.setOrder(this);
		this.items.add(item);
	}

	public Customer getCustomer() {
		return this.customer;
	}

	public OrderStatus getStatus() {
		return this.status;
	}

	public void setStatus(OrderStatus status) {
		this.status = status;
	}

	public Set<OrderItem> getItems() {
		return this.items;
	}

}
