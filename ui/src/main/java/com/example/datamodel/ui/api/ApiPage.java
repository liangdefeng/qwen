package com.example.datamodel.ui.api;

import java.util.List;

/**
 * The envelope every list endpoint returns — Spring Data's {@code PagedModel} serialized as
 * {@code {"content": [...], "page": {...}}}.
 */
public record ApiPage<T>(List<T> content, Meta page) {

	public record Meta(int size, int number, long totalElements, int totalPages) {
	}

}
