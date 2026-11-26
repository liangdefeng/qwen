package com.example.datamodel.permission;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;

import java.util.List;
import java.util.Optional;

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

/**
 * Service-layer unit test: no Spring context, collaborators are mocks.
 */
@ExtendWith(MockitoExtension.class)
class PermissionServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	@Mock
	private PermissionRepository permissions;

	private PermissionService service;

	@BeforeEach
	void createService() {
		this.service = new PermissionService(this.permissions);
	}

	@Test
	void shouldReturnMappedPage_whenListingPermissions() {
		given(this.permissions.findAll(PAGEABLE))
			.willReturn(new PageImpl<>(List.of(permission(1L, "product:read", "Read products"))));

		Page<PermissionResponse> page = this.service.findAll(PAGEABLE);

		assertThat(page.getContent()).containsExactly(new PermissionResponse(1L, "product:read", "Read products"));
	}

	@Test
	void shouldReturnPermission_whenIdExists() {
		given(this.permissions.findById(1L)).willReturn(Optional.of(permission(1L, "product:read", "Read products")));

		PermissionResponse response = this.service.findById(1L);

		assertThat(response).isEqualTo(new PermissionResponse(1L, "product:read", "Read products"));
	}

	@Test
	void shouldThrowNotFound_whenIdDoesNotExist() {
		given(this.permissions.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Permission 99 not found");
	}

	@Test
	void shouldCreatePermission_whenNameIsAvailable() {
		given(this.permissions.existsByName("product:read")).willReturn(false);
		given(this.permissions.save(any(Permission.class))).willAnswer(invocation -> {
			Permission toSave = invocation.getArgument(0);
			return permission(7L, toSave.getName(), toSave.getDescription());
		});

		PermissionResponse response = this.service.create(new PermissionRequest("product:read", "Read products"));

		assertThat(response).isEqualTo(new PermissionResponse(7L, "product:read", "Read products"));
	}

	@Test
	void shouldThrowConflict_whenNameAlreadyExists() {
		given(this.permissions.existsByName("product:read")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(new PermissionRequest("product:read", "Read products")))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A permission named 'product:read' already exists");

		then(this.permissions).should(never()).save(any());
	}

	@Test
	void shouldUpdatePermissionInPlace_whenNameIsAvailableForThatId() {
		given(this.permissions.findById(1L)).willReturn(Optional.of(permission(1L, "product:read", "before")));
		given(this.permissions.existsByNameAndIdNot("product:view", 1L)).willReturn(false);

		PermissionResponse response = this.service.update(1L, new PermissionRequest("product:view", "after"));

		assertThat(response).isEqualTo(new PermissionResponse(1L, "product:view", "after"));
		// The entity is managed, so dirty checking flushes the change; no explicit save.
		then(this.permissions).should(never()).save(any());
	}

	@Test
	void shouldThrowConflict_whenUpdateCollidesWithAnotherPermissionName() {
		given(this.permissions.findById(1L)).willReturn(Optional.of(permission(1L, "product:read", "before")));
		given(this.permissions.existsByNameAndIdNot("product:write", 1L)).willReturn(true);

		assertThatThrownBy(() -> this.service.update(1L, new PermissionRequest("product:write", "after")))
			.isInstanceOf(ConflictException.class);

		then(this.permissions).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownPermission() {
		given(this.permissions.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, new PermissionRequest("product:read", null)))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Permission 99 not found");
	}

	@Test
	void shouldDeleteAndFlush_whenPermissionExists() {
		given(this.permissions.existsById(1L)).willReturn(true);

		this.service.delete(1L);

		then(this.permissions).should().deleteById(1L);
		then(this.permissions).should().flush();
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownPermission() {
		given(this.permissions.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Permission 99 not found");

		then(this.permissions).should(never()).deleteById(anyLong());
		then(this.permissions).should(never()).flush();
	}

	@Test
	void shouldPropagateConstraintViolation_whenPermissionIsStillGrantedToARole() {
		given(this.permissions.existsById(1L)).willReturn(true);
		willThrow(new DataIntegrityViolationException("fk_role_permissions_permission")).given(this.permissions)
			.flush();

		// The service must not swallow this: ApiExceptionHandler turns it into a 409.
		assertThatThrownBy(() -> this.service.delete(1L)).isInstanceOf(DataIntegrityViolationException.class);
	}

	private static Permission permission(long id, String name, String description) {
		Permission permission = new Permission(name, description);
		ReflectionTestUtils.setField(permission, "id", id);
		return permission;
	}

}
