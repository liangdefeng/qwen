package com.example.datamodel.product;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

import org.hibernate.annotations.BatchSize;

import com.example.datamodel.category.Category;
import com.example.datamodel.persistence.AbstractAuditedEntity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

@Entity
@Table(name = "products")
public class Product extends AbstractAuditedEntity {

	@Column(nullable = false, length = 200)
	private String name;

	@Column(length = 1000)
	private String description;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal price;

	@Column(nullable = false)
	private int quantityInStock;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "category_id", nullable = false)
	private Category category;

	// A product carries several SKUs. Both sides of this association are mapped, which the one-way
	// rule elsewhere in this codebase exists to prevent - but that rule exists to stop a *package*
	// cycle, and ProductSku lives in this same package. The service needs the path back from a SKU
	// to its product, to ask "is this code already taken by a different product?".
	//
	// Deliberately absent from the @EntityGraph on the paged finders: fetching a to-many alongside
	// firstResult/maxResults makes Hibernate apply the limit in memory and return short pages. It
	// is in the findById graph, where nothing is paged, and @BatchSize keeps the list case to one
	// extra query for the whole page instead of one per row.
	@OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
	@BatchSize(size = 100)
	private Set<ProductSku> skus = new LinkedHashSet<>();

	protected Product() {
	}

	public Product(String name, String description, BigDecimal price, int quantityInStock, Category category) {
		this.name = name;
		this.description = description;
		this.price = price;
		this.quantityInStock = quantityInStock;
		this.category = category;
	}

	/** Attaches a new SKU, setting the back-reference the {@code mappedBy} side requires. */
	public void addSku(String code) {
		ProductSku sku = new ProductSku(code);
		sku.setProduct(this);
		this.skus.add(sku);
	}

	public Set<ProductSku> getSkus() {
		return this.skus;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return this.description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public BigDecimal getPrice() {
		return this.price;
	}

	public void setPrice(BigDecimal price) {
		this.price = price;
	}

	public int getQuantityInStock() {
		return this.quantityInStock;
	}

	public void setQuantityInStock(int quantityInStock) {
		this.quantityInStock = quantityInStock;
	}

	public Category getCategory() {
		return this.category;
	}

	public void setCategory(Category category) {
		this.category = category;
	}

}
