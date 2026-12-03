package com.example.datamodel.order;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, Long> {

	// customer is LAZY and the response flattens it, so it is fetched here rather than touched
	// after the transaction. items is left out of the paged finders - see the note on Order.items.
	@EntityGraph(attributePaths = "customer")
	Page<Order> findAll(Pageable pageable);

	@EntityGraph(attributePaths = "customer")
	Page<Order> findByCustomerId(Long customerId, Pageable pageable);

	// Not paged, so the whole object graph can be fetched in one query.
	@EntityGraph(attributePaths = { "customer", "items", "items.product" })
	Optional<Order> findById(Long id);

}
