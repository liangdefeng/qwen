package com.example.datamodel.customer;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a customer. Validation lives here, at the API boundary,
 * rather than on the entity.
 */
public record CustomerRequest(

		@NotBlank @Size(max = 200) String name,

		@NotBlank @Email @Size(max = 255) String email,

		@Size(max = 500) String shippingAddress) {

}
