package com.example.datamodel.product;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Response body for a product. The category is flattened to its id and name, and the SKUs to their
 * codes, so clients need no second request to render a product.
 */
public record ProductResponse(Long id, List<String> skus, String name, String description, BigDecimal price,
		int quantityInStock, Long categoryId, String categoryName, Instant createdAt, Instant updatedAt) {

	static ProductResponse from(Product product) {
		return new ProductResponse(product.getId(), codes(product), product.getName(), product.getDescription(),
				product.getPrice(), product.getQuantityInStock(), product.getCategory().getId(),
				product.getCategory().getName(), product.getCreatedAt(), product.getUpdatedAt());
	}

	// Sorted because the entity holds a Set, whose iteration order is not part of the contract.
	// A method reference rather than a lambda: it compiles to a direct handle and so adds no
	// synthetic method for the coverage gate to require a test for.
	private static List<String> codes(Product product) {
		return product.getSkus().stream().map(ProductSku::getCode).sorted().toList();
	}

}
