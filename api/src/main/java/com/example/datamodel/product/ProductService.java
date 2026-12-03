package com.example.datamodel.product;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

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

	private final ProductSkuRepository skus;

	private final CategoryRepository categories;

	public ProductService(ProductRepository products, ProductSkuRepository skus, CategoryRepository categories) {
		this.products = products;
		this.skus = skus;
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
		assertSkusAvailable(request.skus(), null);
		Category category = this.categories.findById(request.categoryId())
			.orElseThrow(() -> new NotFoundException("Category", request.categoryId()));
		Product product = new Product(request.name(), request.description(), request.price(),
				request.quantityInStock(), category);
		request.skus().forEach(product::addSku);
		return ProductResponse.from(this.products.save(product));
	}

	@Transactional
	public ProductResponse update(Long id, ProductRequest request) {
		Product product = this.products.findById(id).orElseThrow(() -> notFound(id));
		assertSkusAvailable(request.skus(), id);
		if (!product.getCategory().getId().equals(request.categoryId())) {
			product.setCategory(this.categories.findById(request.categoryId())
				.orElseThrow(() -> new NotFoundException("Category", request.categoryId())));
		}
		product.setName(request.name());
		product.setDescription(request.description());
		product.setPrice(request.price());
		product.setQuantityInStock(request.quantityInStock());
		replaceSkus(product, request.skus());
		return ProductResponse.from(product);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.products.existsById(id)) {
			throw notFound(id);
		}
		this.products.deleteById(id);
		// Flush inside the transaction so a foreign-key violation from order_items still
		// referencing this product is raised here and answered with 409, rather than at commit
		// time once a 204 has already been written. This became load-bearing when order_items grew
		// a product_id foreign key; before that nothing referenced products.
		this.products.flush();
	}

	/**
	 * Rejects a code that is already taken, and one repeated within the same request. The second
	 * check is worth doing here even though the unique constraint would also catch it: the
	 * constraint surfaces as a generic 409, this names the offending code.
	 *
	 * @param productId the product being updated, or {@code null} on create
	 */
	private void assertSkusAvailable(List<String> codes, Long productId) {
		Set<String> seen = new LinkedHashSet<>();
		for (String code : codes) {
			if (!seen.add(code) || isTaken(code, productId)) {
				throw skuTaken(code);
			}
		}
	}

	private boolean isTaken(String code, Long productId) {
		return (productId == null) ? this.skus.existsByCode(code)
				: this.skus.existsByCodeAndProduct_IdNot(code, productId);
	}

	// Replaces the whole set rather than diffing it. The clear has to be flushed before the new
	// codes are added: Hibernate orders entity inserts ahead of collection removes, so a code
	// present in both the old and the new set would be re-inserted while its old row still exists,
	// and the unique constraint on product_skus.code would reject it.
	private void replaceSkus(Product product, List<String> codes) {
		product.getSkus().clear();
		this.products.flush();
		codes.forEach(product::addSku);
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Product", id);
	}

	private static ConflictException skuTaken(String sku) {
		return new ConflictException("A product with SKU '%s' already exists".formatted(sku));
	}

}
