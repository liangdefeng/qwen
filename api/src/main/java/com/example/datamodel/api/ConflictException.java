package com.example.datamodel.api;

/**
 * Signals that the request collides with existing data. Rendered as HTTP 409.
 */
public class ConflictException extends RuntimeException {

	public ConflictException(String message) {
		super(message);
	}

}
