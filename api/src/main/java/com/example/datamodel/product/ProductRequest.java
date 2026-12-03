package com.example.datamodel.product;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * Request body for creating and updating a product. A product must carry at least one SKU; the
 * container-element constraints mean each one is checked for blankness and length individually.
 */
public record ProductRequest(

		@NotEmpty List<@NotBlank @Size(max = 64) String> skus,

		@NotBlank @Size(max = 200) String name,

		@Size(max = 1000) String description,

		@NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal price,

		@NotNull @PositiveOrZero Integer quantityInStock,

		@NotNull Long categoryId) {

}
