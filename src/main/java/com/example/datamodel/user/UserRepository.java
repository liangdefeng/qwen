package com.example.datamodel.user;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

	boolean existsByUsername(String username);

	boolean existsByUsernameAndIdNot(String username, Long id);

	// Fetches roles and their permissions in the same query, because this is the lookup Spring
	// Security performs on every authenticated request: without the graph it would issue one
	// query per role and one per permission.
	@EntityGraph(attributePaths = { "roles", "roles.permissions" })
	Optional<User> findByUsername(String username);

	@EntityGraph(attributePaths = "roles")
	Page<User> findAll(Pageable pageable);

	@EntityGraph(attributePaths = "roles")
	Optional<User> findById(Long id);

}
