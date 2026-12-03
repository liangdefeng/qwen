package com.example.datamodel.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Response body for an order. The customer is flattened to its id and name, and each line carries
 * the price it was placed at plus its own subtotal, so a client can render an invoice without
 * recomputing anything or making a second request for the products.
 */
public record OrderResponse(Long id, Long customerId, String customerName, OrderStatus status,
		List<OrderItemResponse> items, BigDecimal total, Instant createdAt, Instant updatedAt) {

	public record OrderItemResponse(Long productId, String productName, int quantity, BigDecimal unitPrice,
			BigDecimal lineTotal) {
	}

	static OrderResponse from(Order order) {
		List<OrderItemResponse> lines = new ArrayList<>();
		BigDecimal total = BigDecimal.ZERO;
		// A plain loop rather than a stream: a running total would need a mutable holder in a
		// stream, and the branches here stay reachable without conjuring a non-empty collection.
		for (OrderItem item : order.getItems()) {
			lines.add(new OrderItemResponse(item.getProduct().getId(), item.getProduct().getName(),
					item.getQuantity(), item.getUnitPrice(), item.lineTotal()));
			total = total.add(item.lineTotal());
		}
		return new OrderResponse(order.getId(), order.getCustomer().getId(), order.getCustomer().getName(),
				order.getStatus(), List.copyOf(lines), total, order.getCreatedAt(), order.getUpdatedAt());
	}

}
