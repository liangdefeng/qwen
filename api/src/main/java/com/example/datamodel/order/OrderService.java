package com.example.datamodel.order;

import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.customer.Customer;
import com.example.datamodel.customer.CustomerRepository;
import com.example.datamodel.product.Product;
import com.example.datamodel.product.ProductRepository;

/**
 * Placing and moving orders, and the stock effects that go with them.
 *
 * <p>Everything here happens inside one transaction, which is what makes the stock decrement safe:
 * a line that cannot be fulfilled throws, and the decrements already applied to earlier lines in
 * the same request roll back with it.
 */
@Service
public class OrderService {

	// The legal moves, as a table rather than a switch so the whole lifecycle reads at once.
	// SHIPPED and CANCELLED are terminal: the goods have left, or the stock has already been
	// given back and giving it back twice would inflate inventory.
	private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = Map
		.of(OrderStatus.PENDING, Set.of(OrderStatus.PAID, OrderStatus.CANCELLED), OrderStatus.PAID,
				Set.of(OrderStatus.SHIPPED, OrderStatus.CANCELLED), OrderStatus.SHIPPED, Set.of(),
				OrderStatus.CANCELLED, Set.of());

	private final OrderRepository orders;

	private final CustomerRepository customers;

	private final ProductRepository products;

	public OrderService(OrderRepository orders, CustomerRepository customers, ProductRepository products) {
		this.orders = orders;
		this.customers = customers;
		this.products = products;
	}

	@Transactional(readOnly = true)
	public Page<OrderResponse> findAll(Pageable pageable, Long customerId) {
		Page<Order> page = (customerId == null) ? this.orders.findAll(pageable)
				: this.orders.findByCustomerId(customerId, pageable);
		return page.map(OrderResponse::from);
	}

	@Transactional(readOnly = true)
	public OrderResponse findById(Long id) {
		return this.orders.findById(id).map(OrderResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public OrderResponse place(OrderRequest request) {
		Customer customer = this.customers.findById(request.customerId())
			.orElseThrow(() -> new NotFoundException("Customer", request.customerId()));
		Order order = new Order(customer);
		for (OrderRequest.OrderItemRequest line : request.items()) {
			Product product = this.products.findById(line.productId())
				.orElseThrow(() -> new NotFoundException("Product", line.productId()));
			if (product.getQuantityInStock() < line.quantity()) {
				throw insufficientStock(product, line.quantity());
			}
			// Decrement before the next line is checked, so two lines asking for the same product
			// cannot between them oversell it.
			product.setQuantityInStock(product.getQuantityInStock() - line.quantity());
			// Snapshot the price here: repricing the product later must not rewrite this order.
			order.addItem(product, line.quantity(), product.getPrice());
		}
		return OrderResponse.from(this.orders.save(order));
	}

	@Transactional
	public OrderResponse changeStatus(Long id, OrderStatusRequest request) {
		Order order = this.orders.findById(id).orElseThrow(() -> notFound(id));
		OrderStatus target = request.status();
		if (!ALLOWED_TRANSITIONS.get(order.getStatus()).contains(target)) {
			throw illegalTransition(order.getStatus(), target);
		}
		// Cancelling is what gives the stock back; shipping and paying do not move inventory.
		if (target == OrderStatus.CANCELLED) {
			restoreStock(order);
		}
		order.setStatus(target);
		return OrderResponse.from(order);
	}

	@Transactional
	public void delete(Long id) {
		Order order = this.orders.findById(id).orElseThrow(() -> notFound(id));
		// Only a cancelled order may be removed. A paid or shipped one is a financial record, and
		// deleting it would take the audit trail with it; cancelling is the reversible alternative.
		if (order.getStatus() != OrderStatus.CANCELLED) {
			throw new ConflictException(
					"Only a cancelled order can be deleted; order %d is %s".formatted(id, order.getStatus()));
		}
		this.orders.delete(order);
	}

	private void restoreStock(Order order) {
		for (OrderItem item : order.getItems()) {
			Product product = item.getProduct();
			product.setQuantityInStock(product.getQuantityInStock() + item.getQuantity());
		}
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Order", id);
	}

	private static ConflictException insufficientStock(Product product, int requested) {
		return new ConflictException("Insufficient stock for product '%s': requested %d, available %d".formatted(
				product.getName(), requested, product.getQuantityInStock()));
	}

	private static ConflictException illegalTransition(OrderStatus from, OrderStatus to) {
		return new ConflictException("An order cannot move from %s to %s".formatted(from, to));
	}

}
