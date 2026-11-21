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

	private static final ProductRequest REQUEST = new ProductRequest("HW-0001", "Mechanical Keyboard", "Tenkeyless",
			new BigDecimal("89.99"), 42, 1L);

	@Mock
	private ProductRepository products;

	@Mock
	private CategoryRepository categories;

	private ProductService service;

	@BeforeEach
	void createService() {
		this.service = new ProductService(this.products, this.categories);
	}

	@Test
	void shouldReturnAllProducts_whenNoCategoryFilterIsGiven() {
		given(this.products.findAll(PAGEABLE))
			.willReturn(new PageImpl<>(List.of(product(10L, "HW-0001", category(1L, "Hardware")))));

		Page<ProductResponse> page = this.service.findAll(PAGEABLE, null);

		assertThat(page.getContent()).singleElement().satisfies(response -> {
			assertThat(response.sku()).isEqualTo("HW-0001");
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
			.willReturn(Optional.of(product(10L, "HW-0001", category(1L, "Hardware"))));

		ProductResponse response = this.service.findById(10L);

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.sku()).isEqualTo("HW-0001");
		assertThat(response.categoryId()).isEqualTo(1L);
		assertThat(response.categoryName()).isEqualTo("Hardware");
	}

	@Test
	void shouldThrowNotFound_whenProductDoesNotExist() {
		given(this.products.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Product 99 not found");
	}

	@Test
	void shouldCreateProduct_whenSkuIsAvailableAndCategoryExists() {
		Category hardware = category(1L, "Hardware");
		given(this.products.existsBySku("HW-0001")).willReturn(false);
		given(this.categories.findById(1L)).willReturn(Optional.of(hardware));
		given(this.products.save(any(Product.class)))
			.willAnswer(invocation -> product(10L, invocation.<Product>getArgument(0), hardware));

		ProductResponse response = this.service.create(REQUEST);

		assertThat(response.id()).isEqualTo(10L);
		assertThat(response.sku()).isEqualTo("HW-0001");
		assertThat(response.price()).isEqualByComparingTo("89.99");
		assertThat(response.quantityInStock()).isEqualTo(42);
		assertThat(response.categoryName()).isEqualTo("Hardware");
	}

	@Test
	void shouldThrowConflict_whenSkuAlreadyExists() {
		given(this.products.existsBySku("HW-0001")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(REQUEST)).isInstanceOf(ConflictException.class)
			.hasMessage("A product with SKU 'HW-0001' already exists");

		then(this.products).should(never()).save(any());
		then(this.categories).should(never()).findById(anyLong());
	}

	@Test
	void shouldThrowNotFound_whenCategoryDoesNotExist() {
		given(this.products.existsBySku("HW-0001")).willReturn(false);
		given(this.categories.findById(1L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.create(REQUEST)).isInstanceOf(NotFoundException.class)
			.hasMessage("Category 1 not found");

		then(this.products).should(never()).save(any());
	}

	@Test
	void shouldMoveProductToAnotherCategory_whenCategoryIdChanges() {
		Product existing = product(10L, "HW-0001", category(1L, "Hardware"));
		given(this.products.findById(10L)).willReturn(Optional.of(existing));
		given(this.products.existsBySkuAndIdNot("HW-0001", 10L)).willReturn(false);
		given(this.categories.findById(2L)).willReturn(Optional.of(category(2L, "Software")));

		ProductResponse response = this.service.update(10L, new ProductRequest("HW-0001", "Mechanical Keyboard",
				"Tenkeyless", new BigDecimal("79.99"), 40, 2L));

		assertThat(response.categoryId()).isEqualTo(2L);
		assertThat(response.categoryName()).isEqualTo("Software");
		assertThat(response.price()).isEqualByComparingTo("79.99");
		assertThat(response.quantityInStock()).isEqualTo(40);
	}

	@Test
	void shouldNotLookUpCategory_whenCategoryIdIsUnchanged() {
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, "HW-0001", category(1L, "Hardware"))));
		given(this.products.existsBySkuAndIdNot("HW-0001", 10L)).willReturn(false);

		ProductResponse response = this.service.update(10L, REQUEST);

		assertThat(response.categoryId()).isEqualTo(1L);
		then(this.categories).should(never()).findById(anyLong());
	}

	@Test
	void shouldThrowConflict_whenUpdatedSkuBelongsToAnotherProduct() {
		given(this.products.findById(10L))
			.willReturn(Optional.of(product(10L, "HW-0001", category(1L, "Hardware"))));
		given(this.products.existsBySkuAndIdNot("HW-0001", 10L)).willReturn(true);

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
			.willReturn(Optional.of(product(10L, "HW-0001", category(1L, "Hardware"))));
		given(this.products.existsBySkuAndIdNot("HW-0001", 10L)).willReturn(false);
		given(this.categories.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(10L, new ProductRequest("HW-0001", "Mechanical Keyboard",
			"Tenkeyless", new BigDecimal("89.99"), 42, 99L))).isInstanceOf(NotFoundException.class)
			.hasMessage("Category 99 not found");
	}

	@Test
	void shouldDeleteProduct_whenItExists() {
		given(this.products.existsById(10L)).willReturn(true);

		this.service.delete(10L);

		then(this.products).should().deleteById(10L);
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

	private static Product product(long id, String sku, Category category) {
		Product product = new Product(sku, "Mechanical Keyboard", "Tenkeyless", new BigDecimal("89.99"), 42, category);
		ReflectionTestUtils.setField(product, "id", id);
		return product;
	}

	private static Product product(long id, Product template, Category category) {
		Product product = new Product(template.getSku(), template.getName(), template.getDescription(),
				template.getPrice(), template.getQuantityInStock(), category);
		ReflectionTestUtils.setField(product, "id", id);
		return product;
	}

}
