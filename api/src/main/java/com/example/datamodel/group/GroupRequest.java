package com.example.datamodel.group;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a group. {@code roleIds} replaces the group's whole role
 * set, so an empty list clears it.
 */
public record GroupRequest(

		@NotBlank @Size(max = 100) String name,

		@Size(max = 500) String description,

		@NotNull List<Long> roleIds) {

}
