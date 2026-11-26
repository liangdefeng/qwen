package com.example.datamodel.user;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for replacing a user. Identical to {@link UserCreateRequest} except that
 * {@code password} may be omitted: a {@code null} password keeps the existing hash, which is what
 * makes "disable this account" or "change these roles" possible without knowing the password.
 */
public record UserUpdateRequest(

		@NotBlank @Size(max = 100) String username,

		@Size(min = 8, max = 72) String password,

		boolean enabled,

		@NotNull List<Long> roleIds) {

}
