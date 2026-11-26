package com.example.datamodel.category;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CategoryRepository extends JpaRepository<Category, Long> {

	boolean existsByName(String name);

	boolean existsByNameAndIdNot(String name, Long id);

	// One query with a nullable pattern rather than two methods, so the service has no branch to
	// cover. :search arrives already lower-cased and wrapped in % — see Search.likePattern.
	@Query("select c from Category c where :search is null or lower(c.name) like :search")
	Page<Category> search(@Param("search") String search, Pageable pageable);

}
