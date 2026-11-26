package com.example.datamodel.role;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a role. {@code permissionIds} replaces the role's whole
 * permission set, so an empty list clears it.
 */
public record RoleRequest(

		@NotBlank @Size(max = 50) String name,

		@Size(max = 500) String description,

		@NotNull List<Long> permissionIds) {

}
