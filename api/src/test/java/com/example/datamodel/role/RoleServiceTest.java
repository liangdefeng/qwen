package com.example.datamodel.role;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;

/**
 * Service-layer unit test: no Spring context, collaborators are mocks.
 */
@ExtendWith(MockitoExtension.class)
class RoleServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	@Mock
	private RoleRepository roles;

	@Mock
	private PermissionRepository permissions;

	private RoleService service;

	@BeforeEach
	void createService() {
		this.service = new RoleService(this.roles, this.permissions);
	}

	@Test
	void shouldReturnMappedPage_whenListingRoles() {
		given(this.roles.findAll(PAGEABLE))
			.willReturn(new PageImpl<>(List.of(role(1L, "READER", "Read only", Set.of(readPermission())))));

		Page<RoleResponse> page = this.service.findAll(PAGEABLE);

		assertThat(page.getContent())
			.containsExactly(new RoleResponse(1L, "READER", "Read only", List.of("product:read")));
	}

	@Test
	void shouldReturnRole_whenIdExists() {
		given(this.roles.findById(1L))
			.willReturn(Optional.of(role(1L, "READER", "Read only", Set.of(readPermission()))));

		RoleResponse response = this.service.findById(1L);

		assertThat(response).isEqualTo(new RoleResponse(1L, "READER", "Read only", List.of("product:read")));
	}

	@Test
	void shouldThrowNotFound_whenIdDoesNotExist() {
		given(this.roles.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");
	}

	@Test
	void shouldCreateRoleWithItsPermissions_whenNameIsAvailable() {
		given(this.roles.existsByName("CATALOGUE_EDITOR")).willReturn(false);
		given(this.permissions.findAllById(List.of(1L, 2L)))
			.willReturn(List.of(permission(1L, "product:read"), permission(2L, "product:write")));
		given(this.roles.save(any(Role.class))).willAnswer(invocation -> {
			Role toSave = invocation.getArgument(0);
			return role(7L, toSave.getName(), toSave.getDescription(), toSave.getPermissions());
		});

		RoleResponse response = this.service
			.create(new RoleRequest("CATALOGUE_EDITOR", "Maintains the catalogue", List.of(1L, 2L)));

		assertThat(response).isEqualTo(new RoleResponse(7L, "CATALOGUE_EDITOR", "Maintains the catalogue",
				List.of("product:read", "product:write")));
	}

	@Test
	void shouldThrowConflict_whenNameAlreadyExists() {
		given(this.roles.existsByName("READER")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(new RoleRequest("READER", "duplicate", List.of())))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A role named 'READER' already exists");

		then(this.roles).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenCreatingRoleWithAnUnknownPermission() {
		given(this.roles.existsByName("EDITOR")).willReturn(false);
		given(this.permissions.findAllById(List.of(1L, 99L))).willReturn(List.of(permission(1L, "product:read")));

		assertThatThrownBy(() -> this.service.create(new RoleRequest("EDITOR", null, List.of(1L, 99L))))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Permission 99 not found");

		then(this.roles).should(never()).save(any());
	}

	@Test
	void shouldReplaceTheWholePermissionSet_whenUpdatingRole() {
		Role existing = role(1L, "READER", "before", new LinkedHashSet<>(List.of(readPermission())));
		given(this.roles.findById(1L)).willReturn(Optional.of(existing));
		given(this.roles.existsByNameAndIdNot("EDITOR", 1L)).willReturn(false);
		given(this.permissions.findAllById(List.of(2L))).willReturn(List.of(permission(2L, "product:write")));

		RoleResponse response = this.service.update(1L, new RoleRequest("EDITOR", "after", List.of(2L)));

		assertThat(response).isEqualTo(new RoleResponse(1L, "EDITOR", "after", List.of("product:write")));
		assertThat(existing.getPermissions()).extracting(Permission::getName).containsExactly("product:write");
		then(this.roles).should(never()).save(any());
	}

	@Test
	void shouldLeaveTheRoleUntouched_whenUpdateNamesAnUnknownPermission() {
		Role existing = role(1L, "READER", "before", new LinkedHashSet<>(List.of(readPermission())));
		given(this.roles.findById(1L)).willReturn(Optional.of(existing));
		given(this.roles.existsByNameAndIdNot("EDITOR", 1L)).willReturn(false);
		given(this.permissions.findAllById(List.of(99L))).willReturn(List.of());

		assertThatThrownBy(() -> this.service.update(1L, new RoleRequest("EDITOR", "after", List.of(99L))))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Permission 99 not found");

		assertThat(existing.getName()).isEqualTo("READER");
		assertThat(existing.getPermissions()).extracting(Permission::getName).containsExactly("product:read");
	}

	@Test
	void shouldThrowConflict_whenUpdateCollidesWithAnotherRoleName() {
		given(this.roles.findById(1L)).willReturn(Optional.of(role(1L, "READER", "before", Set.of())));
		given(this.roles.existsByNameAndIdNot("ADMIN", 1L)).willReturn(true);

		assertThatThrownBy(() -> this.service.update(1L, new RoleRequest("ADMIN", "after", List.of())))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A role named 'ADMIN' already exists");

		then(this.roles).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownRole() {
		given(this.roles.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, new RoleRequest("READER", null, List.of())))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");
	}

	@Test
	void shouldDeleteAndFlush_whenRoleExists() {
		given(this.roles.existsById(1L)).willReturn(true);

		this.service.delete(1L);

		then(this.roles).should().deleteById(1L);
		then(this.roles).should().flush();
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownRole() {
		given(this.roles.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");

		then(this.roles).should(never()).deleteById(anyLong());
		then(this.roles).should(never()).flush();
	}

	@Test
	void shouldPropagateConstraintViolation_whenRoleIsStillAssignedToAUser() {
		given(this.roles.existsById(1L)).willReturn(true);
		willThrow(new DataIntegrityViolationException("fk_user_roles_role")).given(this.roles).flush();

		// The service must not swallow this: ApiExceptionHandler turns it into a 409.
		assertThatThrownBy(() -> this.service.delete(1L)).isInstanceOf(DataIntegrityViolationException.class);
	}

	private static Permission readPermission() {
		return permission(1L, "product:read");
	}

	private static Permission permission(long id, String name) {
		Permission permission = new Permission(name, null);
		ReflectionTestUtils.setField(permission, "id", id);
		return permission;
	}

	private static Role role(long id, String name, String description, Set<Permission> permissions) {
		Role role = new Role(name, description);
		ReflectionTestUtils.setField(role, "id", id);
		role.getPermissions().addAll(permissions);
		return role;
	}

}
