package com.example.datamodel.ui.api;

/**
 * Raised when the REST API answers a UI call with an error status. The message carries the problem
 * document's {@code detail} where there is one, so the UI can show the user the same explanation an
 * API client would see rather than a bare status code.
 */
public class ApiCallException extends RuntimeException {

	private final int status;

	public ApiCallException(int status, String detail) {
		super(detail);
		this.status = status;
	}

	public int getStatus() {
		return this.status;
	}

}
