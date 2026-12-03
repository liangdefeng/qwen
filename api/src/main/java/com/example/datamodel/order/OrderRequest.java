package com.example.datamodel.order;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Request body for placing an order. Only the customer and the lines the caller wants; the unit
 * prices, the total and the status are all decided server-side, so none of them can be supplied by
 * a client. An order is placed, not submitted fully formed.
 */
public record OrderRequest(

		@NotNull Long customerId,

		@NotEmpty List<@Valid OrderItemRequest> items) {

	/**
	 * One requested line. The price is deliberately absent: it is snapshotted from the product at
	 * placement time so a client cannot name its own.
	 */
	public record OrderItemRequest(

			@NotNull Long productId,

			@NotNull @Positive Integer quantity) {

	}

}
