package com.example.datamodel.order;

import java.net.URI;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

	private final OrderService orders;

	public OrderController(OrderService orders) {
		this.orders = orders;
	}

	// Newest first: unlike a catalogue, an order list is read as a log.
	@GetMapping
	public PagedModel<OrderResponse> findAll(@RequestParam(name = "customerId", required = false) Long customerId,
			@PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
		return new PagedModel<>(this.orders.findAll(pageable, customerId));
	}

	@GetMapping("/{id}")
	public OrderResponse findById(@PathVariable Long id) {
		return this.orders.findById(id);
	}

	/** Places an order. The verb is "place" rather than "create" because it also moves stock. */
	@PostMapping
	public ResponseEntity<OrderResponse> place(@Valid @RequestBody OrderRequest request) {
		OrderResponse created = this.orders.place(request);
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
			.path("/{id}")
			.buildAndExpand(created.id())
			.toUri();
		return ResponseEntity.created(location).body(created);
	}

	/**
	 * Moves an order to another state. A sub-resource rather than a general PUT: an order's lines
	 * and prices are fixed at placement, so status is the only thing that legitimately changes.
	 */
	@PutMapping("/{id}/status")
	public OrderResponse changeStatus(@PathVariable Long id, @Valid @RequestBody OrderStatusRequest request) {
		return this.orders.changeStatus(id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) {
		this.orders.delete(id);
	}

}
