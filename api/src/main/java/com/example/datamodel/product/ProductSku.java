package com.example.datamodel.product;

import com.example.datamodel.persistence.AbstractEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * One stock-keeping unit of a product. A product carries several: the primary code plus any
 * alternates a supplier, a marketplace or a legacy system still refers to it by.
 *
 * <p>The code is globally unique, which is exactly the guarantee the old single
 * {@code products.sku} column gave — the constraint moved here with the relationship rather than
 * being relaxed.
 *
 * <p>Only the two accessors the service and the response mapping actually call are declared,
 * because under this project's 100% gate every entity accessor has to be reached by a test.
 */
@Entity
@Table(name = "product_skus")
public class ProductSku extends AbstractEntity {

	@Column(nullable = false, length = 64, unique = true)
	private String code;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "product_id", nullable = false)
	private Product product;

	protected ProductSku() {
	}

	public ProductSku(String code) {
		this.code = code;
	}

	public String getCode() {
		return this.code;
	}

	public void setProduct(Product product) {
		this.product = product;
	}

}
