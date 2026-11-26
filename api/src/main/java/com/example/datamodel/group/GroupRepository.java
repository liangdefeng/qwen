package com.example.datamodel.group;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupRepository extends JpaRepository<Group, Long> {

	boolean existsByName(String name);

	boolean existsByNameAndIdNot(String name, Long id);

	// Fetch the role collection with the group so building a response does not issue one extra
	// query per group.
	@EntityGraph(attributePaths = "roles")
	Page<Group> findAll(Pageable pageable);

	@EntityGraph(attributePaths = "roles")
	Optional<Group> findById(Long id);

}
