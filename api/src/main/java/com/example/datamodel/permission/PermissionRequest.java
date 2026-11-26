package com.example.datamodel.permission;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a permission. Validation lives here, at the API
 * boundary, rather than on the entity.
 */
public record PermissionRequest(

		@NotBlank @Size(max = 100) String name,

		@Size(max = 500) String description) {

}
