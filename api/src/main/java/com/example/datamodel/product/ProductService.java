package com.example.datamodel.product;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.category.Category;
import com.example.datamodel.category.CategoryRepository;

@Service
public class ProductService {

	private final ProductRepository products;

	private final CategoryRepository categories;

	public ProductService(ProductRepository products, CategoryRepository categories) {
		this.products = products;
		this.categories = categories;
	}

	@Transactional(readOnly = true)
	public Page<ProductResponse> findAll(Pageable pageable, Long categoryId) {
		Page<Product> page = (categoryId == null) ? this.products.findAll(pageable)
				: this.products.findByCategoryId(categoryId, pageable);
		return page.map(ProductResponse::from);
	}

	@Transactional(readOnly = true)
	public ProductResponse findById(Long id) {
		return this.products.findById(id).map(ProductResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public ProductResponse create(ProductRequest request) {
		if (this.products.existsBySku(request.sku())) {
			throw skuTaken(request.sku());
		}
		Category category = this.categories.findById(request.categoryId())
			.orElseThrow(() -> new NotFoundException("Category", request.categoryId()));
		Product saved = this.products.save(new Product(request.sku(), request.name(), request.description(),
				request.price(), request.quantityInStock(), category));
		return ProductResponse.from(saved);
	}

	@Transactional
	public ProductResponse update(Long id, ProductRequest request) {
		Product product = this.products.findById(id).orElseThrow(() -> notFound(id));
		if (this.products.existsBySkuAndIdNot(request.sku(), id)) {
			throw skuTaken(request.sku());
		}
		if (!product.getCategory().getId().equals(request.categoryId())) {
			product.setCategory(this.categories.findById(request.categoryId())
				.orElseThrow(() -> new NotFoundException("Category", request.categoryId())));
		}
		product.setSku(request.sku());
		product.setName(request.name());
		product.setDescription(request.description());
		product.setPrice(request.price());
		product.setQuantityInStock(request.quantityInStock());
		return ProductResponse.from(product);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.products.existsById(id)) {
			throw notFound(id);
		}
		this.products.deleteById(id);
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Product", id);
	}

	private static ConflictException skuTaken(String sku) {
		return new ConflictException("A product with SKU '%s' already exists".formatted(sku));
	}

}
