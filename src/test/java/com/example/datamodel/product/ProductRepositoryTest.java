package com.example.datamodel.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;

@DataJpaTest
@ActiveProfiles("test")
class ProductRepositoryTest {

	@Autowired
	private ProductRepository products;

	@Autowired
	private CategoryRepository categories;

	@Test
	void findByCategoryIdReturnsOnlyProductsInThatCategory() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Category software = this.categories.save(new Category("Software", null));
		this.products.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));
		this.products.save(new Product("HW-0002", "Monitor", null, new BigDecimal("429.00"), 15, hardware));
		this.products.save(new Product("SW-0001", "IDE Licence", null, new BigDecimal("149.00"), 500, software));

		Page<Product> found = this.products.findByCategoryId(hardware.getId(), PageRequest.of(0, 10));

		assertThat(found.getTotalElements()).isEqualTo(2);
		assertThat(found.getContent()).extracting(Product::getSku).containsExactlyInAnyOrder("HW-0001", "HW-0002");
	}

	@Test
	void findByCategoryIdPagesThroughResults() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		this.products.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));
		this.products.save(new Product("HW-0002", "Monitor", null, new BigDecimal("429.00"), 15, hardware));
		this.products.save(new Product("HW-0003", "Dock", null, new BigDecimal("179.50"), 8, hardware));

		Page<Product> firstPage = this.products.findByCategoryId(hardware.getId(), PageRequest.of(0, 2));

		assertThat(firstPage.getTotalElements()).isEqualTo(3);
		assertThat(firstPage.getTotalPages()).isEqualTo(2);
		assertThat(firstPage.getContent()).hasSize(2);
	}

	@Test
	void existsBySkuDistinguishesNewFromExistingProducts() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product saved = this.products
			.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));

		assertThat(this.products.existsBySku("HW-0001")).isTrue();
		assertThat(this.products.existsBySku("HW-0002")).isFalse();
		assertThat(this.products.existsBySkuAndIdNot("HW-0001", saved.getId())).isFalse();
	}

	@Test
	void findByIdPopulatesTheCategory() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product saved = this.products
			.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));

		Product found = this.products.findById(saved.getId()).orElseThrow();

		assertThat(found.getCategory().getName()).isEqualTo("Hardware");
	}

	@Test
	void refreshesUpdatedAtAndKeepsCreatedAt_whenProductIsModified() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product saved = this.products
			.save(new Product("HW-0001", "Keyboard", null, new BigDecimal("89.99"), 42, hardware));
		Instant createdAt = saved.getCreatedAt();
		this.products.flush();

		saved.setName("Mechanical Keyboard");
		// The UPDATE flush is what fires @PreUpdate; without it the callback never runs.
		this.products.flush();

		assertThat(saved.getCreatedAt()).isEqualTo(createdAt);
		assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(createdAt);
	}

}
