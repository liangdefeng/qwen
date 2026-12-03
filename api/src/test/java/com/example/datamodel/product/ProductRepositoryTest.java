package com.example.datamodel.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;

import jakarta.persistence.EntityManager;

@DataJpaTest
@ActiveProfiles("test")
class ProductRepositoryTest {

	@Autowired
	private ProductRepository products;

	@Autowired
	private ProductSkuRepository skus;

	@Autowired
	private CategoryRepository categories;

	@Autowired
	private EntityManager entityManager;

	@Test
	void findByCategoryIdReturnsOnlyProductsInThatCategory() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Category software = this.categories.save(new Category("Software", null));
		save(hardware, "Keyboard", "HW-0001");
		save(hardware, "Monitor", "HW-0002");
		save(software, "IDE Licence", "SW-0001");

		Page<Product> found = this.products.findByCategoryId(hardware.getId(), PageRequest.of(0, 10));

		assertThat(found.getTotalElements()).isEqualTo(2);
		assertThat(found.getContent()).extracting(Product::getName).containsExactlyInAnyOrder("Keyboard", "Monitor");
	}

	@Test
	void findByCategoryIdPagesThroughResults() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		save(hardware, "Keyboard", "HW-0001");
		save(hardware, "Monitor", "HW-0002");
		save(hardware, "Dock", "HW-0003");

		Page<Product> firstPage = this.products.findByCategoryId(hardware.getId(), PageRequest.of(0, 2));

		assertThat(firstPage.getTotalElements()).isEqualTo(3);
		assertThat(firstPage.getTotalPages()).isEqualTo(2);
		assertThat(firstPage.getContent()).hasSize(2);
	}

	@Test
	void pagedFindReturnsFullPagesEvenThoughEachProductHasSeveralSkus() {
		// The reason skus is NOT in the @EntityGraph of the paged finders: fetching a to-many
		// together with firstResult/maxResults makes Hibernate apply the limit in memory, which
		// would return a single product here instead of two.
		Category hardware = this.categories.save(new Category("Hardware", null));
		save(hardware, "Keyboard", "HW-0001", "HW-0001-B");
		save(hardware, "Monitor", "HW-0002", "HW-0002-B");
		save(hardware, "Dock", "HW-0003", "HW-0003-B");

		Page<Product> page = this.products.findAll(PageRequest.of(0, 2));

		assertThat(page.getTotalElements()).isEqualTo(3);
		assertThat(page.getContent()).hasSize(2);
	}

	@Test
	void findByIdPopulatesTheCategoryAndTheSkusEagerly() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product saved = save(hardware, "Keyboard", "HW-0001", "HW-0001-B");
		// Clear the persistence context so findById genuinely has to load from the database.
		// Without this it returns the very instance save() left behind, whose collection is
		// already populated in memory, and isInitialized() would report true whether or not the
		// @EntityGraph exists - the assertion would prove nothing.
		this.entityManager.flush();
		this.entityManager.clear();

		Product found = this.products.findById(saved.getId()).orElseThrow();

		assertThat(found.getCategory().getName()).isEqualTo("Hardware");
		// A silently dropped @EntityGraph is a performance regression no functional assertion
		// would catch, so check initialization rather than just reading through the proxy.
		assertThat(Hibernate.isInitialized(found.getSkus())).isTrue();
		assertThat(found.getSkus()).extracting(ProductSku::getCode)
			.containsExactlyInAnyOrder("HW-0001", "HW-0001-B");
	}

	@Test
	void deletingAProductTakesItsSkusWithIt() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product saved = save(hardware, "Keyboard", "HW-0001", "HW-0001-B");
		this.products.flush();
		assertThat(this.skus.count()).isEqualTo(2);

		this.products.delete(saved);
		this.products.flush();

		// Without orphanRemoval the child rows would survive and strand the unique codes.
		assertThat(this.skus.count()).isZero();
	}

	@Test
	void refreshesUpdatedAtAndKeepsCreatedAt_whenProductIsModified() {
		Category hardware = this.categories.save(new Category("Hardware", null));
		Product saved = save(hardware, "Keyboard", "HW-0001");
		Instant createdAt = saved.getCreatedAt();
		this.products.flush();

		saved.setName("Mechanical Keyboard");
		// The UPDATE flush is what fires @PreUpdate; without it the callback never runs.
		this.products.flush();

		assertThat(saved.getCreatedAt()).isEqualTo(createdAt);
		assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(createdAt);
	}

	private Product save(Category category, String name, String... skuCodes) {
		Product product = new Product(name, null, new BigDecimal("89.99"), 42, category);
		for (String code : skuCodes) {
			product.addSku(code);
		}
		return this.products.saveAndFlush(product);
	}

}
