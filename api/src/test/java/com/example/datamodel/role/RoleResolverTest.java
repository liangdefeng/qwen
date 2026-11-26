package com.example.datamodel.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.NotFoundException;

/**
 * Service-layer unit test: no Spring context, the repository is a mock.
 */
@ExtendWith(MockitoExtension.class)
class RoleResolverTest {

	@Mock
	private RoleRepository roles;

	private RoleResolver resolver;

	@BeforeEach
	void createResolver() {
		this.resolver = new RoleResolver(this.roles);
	}

	@Test
	void shouldReturnRolesInTheRequestedOrder_whenEveryIdExists() {
		given(this.roles.findAllById(List.of(2L, 1L))).willReturn(List.of(role(1L, "ADMIN"), role(2L, "READER")));

		Set<Role> resolved = this.resolver.resolve(List.of(2L, 1L));

		// Order follows the request rather than whatever order the repository happened to use.
		assertThat(resolved).extracting(Role::getName).containsExactly("READER", "ADMIN");
	}

	@Test
	void shouldCollapseRepeatedIds_whenTheSameRoleIsListedTwice() {
		given(this.roles.findAllById(List.of(1L, 1L))).willReturn(List.of(role(1L, "ADMIN")));

		assertThat(this.resolver.resolve(List.of(1L, 1L))).hasSize(1);
	}

	@Test
	void shouldThrowNotFoundNamingTheMissingId_whenOneIdDoesNotExist() {
		given(this.roles.findAllById(List.of(1L, 99L))).willReturn(List.of(role(1L, "ADMIN")));

		assertThatThrownBy(() -> this.resolver.resolve(List.of(1L, 99L))).isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");
	}

	@Test
	void shouldReturnAnEmptySet_whenNoIdsAreGiven() {
		given(this.roles.findAllById(List.of())).willReturn(List.of());

		assertThat(this.resolver.resolve(List.of())).isEmpty();
	}

	private static Role role(long id, String name) {
		Role role = new Role(name, null);
		ReflectionTestUtils.setField(role, "id", id);
		return role;
	}

}
