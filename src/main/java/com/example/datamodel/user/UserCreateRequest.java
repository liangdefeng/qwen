package com.example.datamodel.user;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating a user. The plaintext {@code password} is accepted here, hashed by the
 * service, and never stored or returned. The 72-character ceiling is BCrypt's own: it silently
 * ignores anything beyond the first 72 bytes, so the limit is enforced here instead.
 */
public record UserCreateRequest(

		@NotBlank @Size(max = 100) String username,

		@NotBlank @Size(min = 8, max = 72) String password,

		boolean enabled,

		@NotNull List<Long> roleIds) {

}
