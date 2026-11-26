package com.example.datamodel.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;

/**
 * Service-layer unit test: no Spring context, collaborators are mocks.
 */
@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	@Mock
	private CategoryRepository categories;

	private CategoryService service;

	@BeforeEach
	void createService() {
		this.service = new CategoryService(this.categories);
	}

	@Test
	void shouldReturnMappedPage_whenListingCategories() {
		given(this.categories.search(null, PAGEABLE))
			.willReturn(new PageImpl<>(List.of(category(1L, "Hardware", "Devices"))));

		Page<CategoryResponse> page = this.service.findAll(PAGEABLE, null);

		assertThat(page.getContent()).containsExactly(new CategoryResponse(1L, "Hardware", "Devices"));
	}

	@Test
	void shouldLowerCaseAndWrapTheTerm_whenSearching() {
		given(this.categories.search("%hard%", PAGEABLE)).willReturn(Page.empty(PAGEABLE));

		this.service.findAll(PAGEABLE, "  HARD  ");

		// One repository method with a nullable pattern, rather than the service branching between
		// "everything" and "matching".
		then(this.categories).should().search("%hard%", PAGEABLE);
	}

	@Test
	void shouldPassANullPattern_whenTheSearchTermIsBlank() {
		given(this.categories.search(null, PAGEABLE)).willReturn(Page.empty(PAGEABLE));

		this.service.findAll(PAGEABLE, "   ");

		then(this.categories).should().search(null, PAGEABLE);
	}

	@Test
	void shouldReturnCategory_whenIdExists() {
		given(this.categories.findById(1L)).willReturn(Optional.of(category(1L, "Hardware", "Devices")));

		CategoryResponse response = this.service.findById(1L);

		assertThat(response).isEqualTo(new CategoryResponse(1L, "Hardware", "Devices"));
	}

	@Test
	void shouldThrowNotFound_whenIdDoesNotExist() {
		given(this.categories.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Category 99 not found");
	}

	@Test
	void shouldCreateCategory_whenNameIsAvailable() {
		given(this.categories.existsByName("Hardware")).willReturn(false);
		given(this.categories.save(any(Category.class))).willAnswer(invocation -> {
			Category toSave = invocation.getArgument(0);
			return category(7L, toSave.getName(), toSave.getDescription());
		});

		CategoryResponse response = this.service.create(new CategoryRequest("Hardware", "Devices"));

		assertThat(response).isEqualTo(new CategoryResponse(7L, "Hardware", "Devices"));
	}

	@Test
	void shouldThrowConflict_whenNameAlreadyExists() {
		given(this.categories.existsByName("Hardware")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(new CategoryRequest("Hardware", "Devices")))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A category named 'Hardware' already exists");

		then(this.categories).should(never()).save(any());
	}

	@Test
	void shouldUpdateCategoryInPlace_whenNameIsAvailableForThatId() {
		given(this.categories.findById(1L)).willReturn(Optional.of(category(1L, "Hardware", "before")));
		given(this.categories.existsByNameAndIdNot("Peripherals", 1L)).willReturn(false);

		CategoryResponse response = this.service.update(1L, new CategoryRequest("Peripherals", "after"));

		assertThat(response).isEqualTo(new CategoryResponse(1L, "Peripherals", "after"));
		// The entity is managed, so dirty checking flushes the change; no explicit save.
		then(this.categories).should(never()).save(any());
	}

	@Test
	void shouldThrowConflict_whenUpdateCollidesWithAnotherCategoryName() {
		given(this.categories.findById(1L)).willReturn(Optional.of(category(1L, "Hardware", "before")));
		given(this.categories.existsByNameAndIdNot("Software", 1L)).willReturn(true);

		assertThatThrownBy(() -> this.service.update(1L, new CategoryRequest("Software", "after")))
			.isInstanceOf(ConflictException.class);

		then(this.categories).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownCategory() {
		given(this.categories.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, new CategoryRequest("Hardware", null)))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Category 99 not found");
	}

	@Test
	void shouldDeleteAndFlush_whenCategoryExists() {
		given(this.categories.existsById(1L)).willReturn(true);

		this.service.delete(1L);

		then(this.categories).should().deleteById(1L);
		then(this.categories).should().flush();
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownCategory() {
		given(this.categories.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Category 99 not found");

		then(this.categories).should(never()).deleteById(anyLong());
		then(this.categories).should(never()).flush();
	}

	@Test
	void shouldPropagateConstraintViolation_whenCategoryStillHasProducts() {
		given(this.categories.existsById(1L)).willReturn(true);
		willThrow(new DataIntegrityViolationException("fk_products_category")).given(this.categories).flush();

		// The service must not swallow this: ApiExceptionHandler turns it into a 409.
		assertThatThrownBy(() -> this.service.delete(1L)).isInstanceOf(DataIntegrityViolationException.class);
	}

	private static Category category(long id, String name, String description) {
		Category category = new Category(name, description);
		ReflectionTestUtils.setField(category, "id", id);
		return category;
	}

}
