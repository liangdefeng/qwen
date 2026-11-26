package com.example.datamodel.role;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleRepository extends JpaRepository<Role, Long> {

	boolean existsByName(String name);

	boolean existsByNameAndIdNot(String name, Long id);

	// Fetch the permission collection with the role so building a response does not issue one
	// extra query per role.
	@EntityGraph(attributePaths = "permissions")
	Page<Role> findAll(Pageable pageable);

	@EntityGraph(attributePaths = "permissions")
	Optional<Role> findById(Long id);

}
