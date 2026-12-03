package com.example.datamodel.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;

/**
 * Slice test for the {@code product_skus} mapping: the derived uniqueness queries the service
 * relies on, and the database constraint that backs them up.
 */
@DataJpaTest
@ActiveProfiles("test")
class ProductSkuRepositoryTest {

	@Autowired
	private ProductSkuRepository skus;

	@Autowired
	private ProductRepository products;

	@Autowired
	private CategoryRepository categories;

	private Category hardware;

	@BeforeEach
	void createCategory() {
		this.hardware = this.categories.save(new Category("Hardware", null));
	}

	@Test
	void existsByCodeDistinguishesFreeFromTakenCodes() {
		Product saved = save("Keyboard", "HW-0001");

		assertThat(this.skus.existsByCode("HW-0001")).isTrue();
		assertThat(this.skus.existsByCode("HW-0002")).isFalse();
		// A product that keeps its own code on update must not be told that code is taken.
		assertThat(this.skus.existsByCodeAndProduct_IdNot("HW-0001", saved.getId())).isFalse();
	}

	@Test
	void existsByCodeAndProduct_IdNotSeesACodeHeldByAnotherProduct() {
		save("Keyboard", "HW-0001");
		Product other = save("Monitor", "HW-0002");

		assertThat(this.skus.existsByCodeAndProduct_IdNot("HW-0001", other.getId())).isTrue();
	}

	@Test
	void theDatabaseRejectsTheSameCodeOnTwoProducts() {
		save("Keyboard", "HW-0001");
		Product duplicate = new Product("Monitor", null, new BigDecimal("429.00"), 15, this.hardware);
		duplicate.addSku("HW-0001");

		// The service pre-check is what produces the readable 409; this is the backstop behind it,
		// and it is why the constraint survived the move off products.sku.
		assertThatThrownBy(() -> this.products.saveAndFlush(duplicate))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	private Product save(String name, String... skuCodes) {
		Product product = new Product(name, null, new BigDecimal("89.99"), 42, this.hardware);
		for (String code : skuCodes) {
			product.addSku(code);
		}
		return this.products.saveAndFlush(product);
	}

}
