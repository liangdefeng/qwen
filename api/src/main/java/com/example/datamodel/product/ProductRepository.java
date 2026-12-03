package com.example.datamodel.product;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {

	// category is LAZY, and the API maps entities to responses inside the service
	// transaction; fetching it eagerly here avoids a lazy-initialization failure.
	//
	// skus is deliberately NOT added to these two: a to-many in the graph of a paged query makes
	// Hibernate apply firstResult/maxResults in memory and hand back short pages. The collection
	// is @BatchSize, so touching it inside the transaction costs one extra query per page.
	@EntityGraph(attributePaths = "category")
	Page<Product> findAll(Pageable pageable);

	@EntityGraph(attributePaths = "category")
	Page<Product> findByCategoryId(Long categoryId, Pageable pageable);

	// Not paged, so both associations can be fetched in the one query.
	@EntityGraph(attributePaths = { "category", "skus" })
	Optional<Product> findById(Long id);

}
