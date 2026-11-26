package com.example.datamodel.category;

/**
 * Response body for a category. A record mapped from the entity so that persistence state is
 * never serialized directly.
 */
public record CategoryResponse(Long id, String name, String description) {

	static CategoryResponse from(Category category) {
		return new CategoryResponse(category.getId(), category.getName(), category.getDescription());
	}

}
