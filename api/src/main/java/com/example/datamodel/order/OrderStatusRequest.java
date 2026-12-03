package com.example.datamodel.order;

import jakarta.validation.constraints.NotNull;

/**
 * Request body for moving an order to another state. Whether the move is legal is decided by
 * {@link OrderService}, not by validation: the constraint is about the order's current state, which
 * a Bean Validation annotation cannot see.
 */
public record OrderStatusRequest(@NotNull OrderStatus status) {

}
