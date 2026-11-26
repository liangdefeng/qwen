package com.example.datamodel.category;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.api.Search;

@Service
public class CategoryService {

	private final CategoryRepository categories;

	public CategoryService(CategoryRepository categories) {
		this.categories = categories;
	}

	@Transactional(readOnly = true)
	public Page<CategoryResponse> findAll(Pageable pageable, String search) {
		return this.categories.search(Search.likePattern(search), pageable).map(CategoryResponse::from);
	}

	@Transactional(readOnly = true)
	public CategoryResponse findById(Long id) {
		return this.categories.findById(id).map(CategoryResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public CategoryResponse create(CategoryRequest request) {
		if (this.categories.existsByName(request.name())) {
			throw nameTaken(request.name());
		}
		Category saved = this.categories.save(new Category(request.name(), request.description()));
		return CategoryResponse.from(saved);
	}

	@Transactional
	public CategoryResponse update(Long id, CategoryRequest request) {
		Category category = this.categories.findById(id).orElseThrow(() -> notFound(id));
		if (this.categories.existsByNameAndIdNot(request.name(), id)) {
			throw nameTaken(request.name());
		}
		category.setName(request.name());
		category.setDescription(request.description());
		return CategoryResponse.from(category);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.categories.existsById(id)) {
			throw notFound(id);
		}
		this.categories.deleteById(id);
		// Flush inside the transaction so a foreign-key violation from products still
		// referencing this category is raised here and can be answered with 409, rather
		// than at commit time once a 204 has already been written to the response.
		this.categories.flush();
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Category", id);
	}

	private static ConflictException nameTaken(String name) {
		return new ConflictException("A category named '%s' already exists".formatted(name));
	}

}
