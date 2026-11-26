package com.example.datamodel.api;

/**
 * Signals that no row matches the identifier a client supplied. Rendered as HTTP 404.
 */
public class NotFoundException extends RuntimeException {

	public NotFoundException(String resource, Object id) {
		super("%s %s not found".formatted(resource, id));
	}

}
