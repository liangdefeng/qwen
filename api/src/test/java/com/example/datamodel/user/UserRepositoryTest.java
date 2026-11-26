package com.example.datamodel.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.hibernate.Hibernate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;

/**
 * Slice test for the {@code users} mapping: the timestamp callbacks, and the {@code @EntityGraph}
 * declarations that stop role and permission loading from turning into N+1 queries.
 */
@DataJpaTest
@ActiveProfiles("test")
class UserRepositoryTest {

	private static final String HASH = "$2a$10$notarealhash";

	@Autowired
	private UserRepository users;

	@Autowired
	private RoleRepository roles;

	@Autowired
	private PermissionRepository permissions;

	@Test
	void refreshesUpdatedAtAndKeepsCreatedAt_whenUserIsModified() {
		User saved = this.users.save(new User("viewer", HASH, true));
		Instant createdAt = saved.getCreatedAt();
		this.users.flush();

		saved.setEnabled(false);
		// The UPDATE flush is what fires @PreUpdate; without it the callback never runs.
		this.users.flush();

		assertThat(saved.getCreatedAt()).isEqualTo(createdAt);
		assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(createdAt);
	}

	@Test
	void findByUsernameInitialisesRolesAndTheirPermissionsInOneLoad() {
		User saved = seedViewerWithReadPermission();

		User found = this.users.findByUsername("viewer").orElseThrow();

		assertThat(found.getId()).isEqualTo(saved.getId());
		// The @EntityGraph is what makes these already loaded rather than lazy proxies; if it were
		// dropped, authenticating a request would fan out into one query per role and permission.
		assertThat(Hibernate.isInitialized(found.getRoles())).isTrue();
		Role role = found.getRoles().iterator().next();
		assertThat(role.getName()).isEqualTo("READER");
		assertThat(Hibernate.isInitialized(role.getPermissions())).isTrue();
		assertThat(role.getPermissions()).extracting(Permission::getName).containsExactly("product:read");
	}

	@Test
	void findByUsernameReturnsEmpty_whenThereIsNoSuchUser() {
		assertThat(this.users.findByUsername("ghost")).isEmpty();
	}

	@Test
	void existsByUsernameDistinguishesNewFromExistingUsers() {
		User saved = this.users.save(new User("viewer", HASH, true));

		assertThat(this.users.existsByUsername("viewer")).isTrue();
		assertThat(this.users.existsByUsername("admin")).isFalse();
		assertThat(this.users.existsByUsernameAndIdNot("viewer", saved.getId())).isFalse();
	}

	@Test
	void findAllInitialisesTheRoleCollection() {
		seedViewerWithReadPermission();

		Page<User> page = this.users.findAll(PageRequest.of(0, 10));

		assertThat(page.getTotalElements()).isEqualTo(1);
		User found = page.getContent().get(0);
		assertThat(Hibernate.isInitialized(found.getRoles())).isTrue();
		assertThat(found.getRoles()).extracting(Role::getName).containsExactly("READER");
	}

	@Test
	void findByIdInitialisesTheRoleCollection() {
		User saved = seedViewerWithReadPermission();

		User found = this.users.findById(saved.getId()).orElseThrow();

		assertThat(Hibernate.isInitialized(found.getRoles())).isTrue();
		assertThat(found.getRoles()).extracting(Role::getName).containsExactly("READER");
	}

	private User seedViewerWithReadPermission() {
		Permission read = this.permissions.save(new Permission("product:read", null));
		Role reader = new Role("READER", null);
		reader.getPermissions().add(read);
		this.roles.save(reader);
		User user = new User("viewer", HASH, true);
		user.getRoles().add(reader);
		return this.users.save(user);
	}

}
