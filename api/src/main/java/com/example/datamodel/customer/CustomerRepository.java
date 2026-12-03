package com.example.datamodel.customer;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

	boolean existsByEmail(String email);

	boolean existsByEmailAndIdNot(String email, Long id);

	// One query with a nullable pattern rather than two methods, so the service has no branch to
	// cover. :search arrives already lower-cased and wrapped in % — see Search.likePattern.
	@Query("select c from Customer c where :search is null or lower(c.name) like :search"
			+ " or lower(c.email) like :search")
	Page<Customer> search(@Param("search") String search, Pageable pageable);

}
