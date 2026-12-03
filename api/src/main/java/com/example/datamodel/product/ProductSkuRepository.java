package com.example.datamodel.product;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductSkuRepository extends JpaRepository<ProductSku, Long> {

	boolean existsByCode(String code);

	// The underscore is explicit about navigating product.id. Spring Data would resolve
	// "ProductId" on its own, but the split removes any doubt about which property is meant.
	boolean existsByCodeAndProduct_IdNot(String code, Long productId);

}
