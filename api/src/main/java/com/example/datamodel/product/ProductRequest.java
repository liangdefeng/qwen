package com.example.datamodel.product;

import java.math.BigDecimal;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a product.
 */
public record ProductRequest(

		@NotBlank @Size(max = 64) String sku,

		@NotBlank @Size(max = 200) String name,

		@Size(max = 1000) String description,

		@NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal price,

		@NotNull @PositiveOrZero Integer quantityInStock,

		@NotNull Long categoryId) {

}
