package com.example.datamodel.product;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Response body for a product. The category is flattened to its id and name so clients do not
 * need a second request to render a product.
 */
public record ProductResponse(Long id, String sku, String name, String description, BigDecimal price,
		int quantityInStock, Long categoryId, String categoryName, Instant createdAt, Instant updatedAt) {

	static ProductResponse from(Product product) {
		return new ProductResponse(product.getId(), product.getSku(), product.getName(), product.getDescription(),
				product.getPrice(), product.getQuantityInStock(), product.getCategory().getId(),
				product.getCategory().getName(), product.getCreatedAt(), product.getUpdatedAt());
	}

}
