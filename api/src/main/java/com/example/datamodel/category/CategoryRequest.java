package com.example.datamodel.category;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a category. Validation lives here, at the API
 * boundary, rather than on the entity.
 */
public record CategoryRequest(

		@NotBlank @Size(max = 100) String name,

		@Size(max = 500) String description) {

}
