package com.example.datamodel.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;

/**
 * Service-layer unit test: no Spring context, collaborators are mocks.
 */
@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	private static final ProductRequest REQUEST = new ProductRequest(List.of("HW-0001"), "Mechanical Keyboard",
			"Tenkeyless", new BigDecimal("89.99"), 42, 1L);

	@Mock
	private ProductRepository products;

	@Mock
	private ProductSkuRepository skus;

	@Mock
	private CategoryRepository categories;

	private ProductService service;

	@BeforeEach
	void createService() {
		this.service = new ProductService(this.products, this.skus, this.categories);
	}

	@Test
	void shouldReturnAllProducts_whenNoCategoryFilterIsGiven() {
		given(this.products.findAll(PAGEABLE))
			.willReturn(new PageImpl<>(List.of(product(10L, category(1L, "Hardware"), "HW-0001"))));

		Page<ProductResponse> page = this.service.findAll(PAGEABLE, null);

		assertThat(page.getContent()).singleElement().satisfies(response -> {
			assertThat(response.skus()).containsExactly("HW-0001");
			assertThat(response.categoryId()).isEqualTo(1L);
			assertThat(response.categoryName()).isEqualTo("Hardware");
		});
		then(this.products).should(never()).findByCategoryId(anyLong(), any());
	}

	@Test
	void shouldReturnOnlyMatchingProducts_whenCategoryFilterIsGiven() {
		given(this.products.findByCategoryId(2L, PAGEABLE)).willReturn(new PageImpl<>(List.of()));

		Page<ProductResponse> page = this.service.findAll(PAGEABLE, 2L);

		assertThat(page.getContent()).isEmpty();
		then(this.products).should(never()).findAll(any(Pageable.class));
	}

	@Test
	void shouldReturnProductWithFlattenedCategory_whenIdExists() {
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, category(1L, "Hardware"), "HW-0001")));

		ProductResponse response = this.service.findById(10L);

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.skus()).containsExactly("HW-0001");
		assertThat(response.categoryId()).isEqualTo(1L);
		assertThat(response.categoryName()).isEqualTo("Hardware");
	}

	@Test
	void shouldReturnEverySkuSorted_whenProductHasSeveral() {
		// A Set has no contractual iteration order, so the response sorts rather than leaking it.
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, category(1L, "Hardware"), "HW-0001-B", "HW-0001")));

		assertThat(this.service.findById(10L).skus()).containsExactly("HW-0001", "HW-0001-B");
	}

	@Test
	void shouldThrowNotFound_whenProductDoesNotExist() {
		given(this.products.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Product 99 not found");
	}

	@Test
	void shouldCreateProductWithItsSkus_whenCodesAreAvailableAndCategoryExists() {
		Category hardware = category(1L, "Hardware");
		given(this.skus.existsByCode("HW-0001")).willReturn(false);
		given(this.categories.findById(1L)).willReturn(Optional.of(hardware));
		given(this.products.save(any(Product.class))).willAnswer(invocation -> {
			Product saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "id", 10L);
			return saved;
		});

		ProductResponse response = this.service.create(REQUEST);

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.skus()).containsExactly("HW-0001");
		assertThat(response.price()).isEqualByComparingTo("89.99");
		assertThat(response.quantityInStock()).isEqualTo(42);
		assertThat(response.categoryName()).isEqualTo("Hardware");
	}

	@Test
	void shouldThrowConflict_whenSkuAlreadyExists() {
		given(this.skus.existsByCode("HW-0001")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(REQUEST)).isInstanceOf(ConflictException.class)
			.hasMessage("A product with SKU 'HW-0001' already exists");

		then(this.products).should(never()).save(any());
		then(this.categories).should(never()).findById(anyLong());
	}

	@Test
	void shouldThrowConflict_whenTheSameSkuIsSentTwiceInOneRequest() {
		// Caught here rather than left to the unique constraint, so the message names the code.
		ProductRequest request = new ProductRequest(List.of("HW-0001", "HW-0001"), "Mechanical Keyboard",
				"Tenkeyless", new BigDecimal("89.99"), 42, 1L);

		assertThatThrownBy(() -> this.service.create(request)).isInstanceOf(ConflictException.class)
			.hasMessage("A product with SKU 'HW-0001' already exists");

		then(this.products).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenCategoryDoesNotExist() {
		given(this.skus.existsByCode("HW-0001")).willReturn(false);
		given(this.categories.findById(1L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.create(REQUEST)).isInstanceOf(NotFoundException.class)
			.hasMessage("Category 1 not found");

		then(this.products).should(never()).save(any());
	}

	@Test
	void shouldMoveProductToAnotherCategory_whenCategoryIdChanges() {
		Product existing = product(10L, category(1L, "Hardware"), "HW-0001");
		given(this.products.findById(10L)).willReturn(Optional.of(existing));
		given(this.skus.existsByCodeAndProduct_IdNot("HW-0001", 10L)).willReturn(false);
		given(this.categories.findById(2L)).willReturn(Optional.of(category(2L, "Software")));

		ProductResponse response = this.service.update(10L, new ProductRequest(List.of("HW-0001"),
				"Mechanical Keyboard", "Tenkeyless", new BigDecimal("79.99"), 40, 2L));

		assertThat(response.categoryId()).isEqualTo(2L);
		assertThat(response.categoryName()).isEqualTo("Software");
		assertThat(response.price()).isEqualByComparingTo("79.99");
		assertThat(response.quantityInStock()).isEqualTo(40);
	}

	@Test
	void shouldReplaceTheWholeSkuSet_whenUpdateChangesTheCodes() {
		Product existing = product(10L, category(1L, "Hardware"), "HW-0001", "HW-0001-B");
		given(this.products.findById(10L)).willReturn(Optional.of(existing));
		given(this.skus.existsByCodeAndProduct_IdNot(any(), anyLong())).willReturn(false);

		ProductResponse response = this.service.update(10L,
				new ProductRequest(List.of("HW-0001", "HW-0001-EU"), "Mechanical Keyboard", "Tenkeyless",
						new BigDecimal("89.99"), 42, 1L));

		assertThat(response.skus()).containsExactly("HW-0001", "HW-0001-EU");
		// The clear has to reach the database before the new rows are inserted, or the unique
		// constraint on a retained code would be violated by the insert landing first.
		then(this.products).should().flush();
	}

	@Test
	void shouldNotLookUpCategory_whenCategoryIdIsUnchanged() {
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, category(1L, "Hardware"), "HW-0001")));
		given(this.skus.existsByCodeAndProduct_IdNot("HW-0001", 10L)).willReturn(false);

		ProductResponse response = this.service.update(10L, REQUEST);

		assertThat(response.categoryId()).isEqualTo(1L);
		then(this.categories).should(never()).findById(anyLong());
	}

	@Test
	void shouldThrowConflict_whenUpdatedSkuBelongsToAnotherProduct() {
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, category(1L, "Hardware"), "HW-0001")));
		given(this.skus.existsByCodeAndProduct_IdNot("HW-0001", 10L)).willReturn(true);

		assertThatThrownBy(() -> this.service.update(10L, REQUEST)).isInstanceOf(ConflictException.class)
			.hasMessage("A product with SKU 'HW-0001' already exists");
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownProduct() {
		given(this.products.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, REQUEST)).isInstanceOf(NotFoundException.class)
			.hasMessage("Product 99 not found");
	}

	@Test
	void shouldThrowNotFound_whenMovingProductToUnknownCategory() {
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, category(1L, "Hardware"), "HW-0001")));
		given(this.skus.existsByCodeAndProduct_IdNot("HW-0001", 10L)).willReturn(false);
		given(this.categories.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(10L, new ProductRequest(List.of("HW-0001"),
				"Mechanical Keyboard", "Tenkeyless", new BigDecimal("89.99"), 42, 99L)))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Category 99 not found");
	}

	@Test
	void shouldDeleteProductAndFlush_whenItExists() {
		given(this.products.existsById(10L)).willReturn(true);

		this.service.delete(10L);

		then(this.products).should().deleteById(10L);
		// The flush is what turns a foreign-key violation from an order line into a 409 here
		// rather than a 500 at commit time, after a 204 has already been written.
		then(this.products).should().flush();
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownProduct() {
		given(this.products.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Product 99 not found");

		then(this.products).should(never()).deleteById(anyLong());
	}

	private static Category category(long id, String name) {
		Category category = new Category(name, null);
		ReflectionTestUtils.setField(category, "id", id);
		return category;
	}

	private static Product product(long id, Category category, String... skuCodes) {
		Product product = new Product("Mechanical Keyboard", "Tenkeyless", new BigDecimal("89.99"), 42, category);
		for (String code : skuCodes) {
			product.addSku(code);
		}
		ReflectionTestUtils.setField(product, "id", id);
		return product;
	}

}
