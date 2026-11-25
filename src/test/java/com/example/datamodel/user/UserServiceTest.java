package com.example.datamodel.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleResolver;

/**
 * Service-layer unit test: no Spring context, collaborators are mocks. The password encoder is a
 * mock too, so these tests assert that hashing is delegated rather than re-implementing BCrypt.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	private static final Instant CREATED_AT = Instant.parse("2026-01-01T00:00:00Z");

	private static final Instant UPDATED_AT = Instant.parse("2026-01-02T00:00:00Z");

	@Mock
	private UserRepository users;

	@Mock
	private RoleResolver roles;

	@Mock
	private PasswordEncoder passwordEncoder;

	private UserService service;

	@BeforeEach
	void createService() {
		this.service = new UserService(this.users, this.roles, this.passwordEncoder);
	}

	@Test
	void shouldReturnMappedPage_whenListingUsers() {
		given(this.users.findAll(PAGEABLE)).willReturn(new PageImpl<>(List.of(user(1L, "admin", "hash", true))));

		Page<UserResponse> page = this.service.findAll(PAGEABLE);

		assertThat(page.getContent())
			.containsExactly(new UserResponse(1L, "admin", true, List.of(), CREATED_AT, UPDATED_AT));
	}

	@Test
	void shouldReturnUserWithoutItsPasswordHash_whenIdExists() {
		given(this.users.findById(1L)).willReturn(Optional.of(user(1L, "admin", "$2a$10$secret", true)));

		UserResponse response = this.service.findById(1L);

		assertThat(response).isEqualTo(new UserResponse(1L, "admin", true, List.of(), CREATED_AT, UPDATED_AT));
		// The response record has no password field at all, so the hash cannot leak by accident.
		assertThat(response.toString()).doesNotContain("$2a$10$secret");
	}

	@Test
	void shouldThrowNotFound_whenIdDoesNotExist() {
		given(this.users.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("User 99 not found");
	}

	@Test
	void shouldStoreTheHashAndNotThePlaintext_whenCreatingUser() {
		given(this.users.existsByUsername("admin")).willReturn(false);
		given(this.passwordEncoder.encode("admin-password")).willReturn("$2a$10$encoded");
		given(this.roles.resolve(List.of(1L))).willReturn(Set.of(role(1L, "ADMIN")));
		given(this.users.save(any(User.class))).willAnswer(invocation -> {
			User toSave = invocation.getArgument(0);
			User saved = user(7L, toSave.getUsername(), toSave.getPasswordHash(), toSave.isEnabled());
			saved.getRoles().addAll(toSave.getRoles());
			return saved;
		});

		UserResponse response = this.service
			.create(new UserCreateRequest("admin", "admin-password", true, List.of(1L)));

		assertThat(response)
			.isEqualTo(new UserResponse(7L, "admin", true, List.of("ADMIN"), CREATED_AT, UPDATED_AT));

		ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
		then(this.users).should().save(captor.capture());
		assertThat(captor.getValue().getPasswordHash()).isEqualTo("$2a$10$encoded");
	}

	@Test
	void shouldThrowConflict_whenUsernameAlreadyExists() {
		given(this.users.existsByUsername("admin")).willReturn(true);

		assertThatThrownBy(
				() -> this.service.create(new UserCreateRequest("admin", "admin-password", true, List.of())))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A user named 'admin' already exists");

		then(this.users).should(never()).save(any());
		then(this.passwordEncoder).should(never()).encode(anyString());
	}

	@Test
	void shouldThrowNotFound_whenCreatingUserWithAnUnknownRole() {
		given(this.users.existsByUsername("admin")).willReturn(false);
		given(this.passwordEncoder.encode("admin-password")).willReturn("$2a$10$encoded");
		given(this.roles.resolve(List.of(99L))).willThrow(new NotFoundException("Role", 99L));

		assertThatThrownBy(
				() -> this.service.create(new UserCreateRequest("admin", "admin-password", true, List.of(99L))))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");

		then(this.users).should(never()).save(any());
	}

	@Test
	void shouldReHashThePassword_whenUpdateSuppliesOne() {
		User existing = user(1L, "admin", "$2a$10$original", true);
		given(this.users.findById(1L)).willReturn(Optional.of(existing));
		given(this.users.existsByUsernameAndIdNot("admin", 1L)).willReturn(false);
		given(this.roles.resolve(List.of())).willReturn(Set.of());
		given(this.passwordEncoder.encode("rotated-password")).willReturn("$2a$10$rotated");

		this.service.update(1L, new UserUpdateRequest("admin", "rotated-password", true, List.of()));

		assertThat(existing.getPasswordHash()).isEqualTo("$2a$10$rotated");
	}

	@Test
	void shouldKeepTheExistingHash_whenUpdateOmitsThePassword() {
		User existing = user(1L, "admin", "$2a$10$original", true);
		given(this.users.findById(1L)).willReturn(Optional.of(existing));
		given(this.users.existsByUsernameAndIdNot("admin", 1L)).willReturn(false);
		given(this.roles.resolve(List.of())).willReturn(Set.of());

		UserResponse response = this.service.update(1L, new UserUpdateRequest("admin", null, false, List.of()));

		// Disabling an account must not require knowing its password.
		assertThat(existing.getPasswordHash()).isEqualTo("$2a$10$original");
		then(this.passwordEncoder).should(never()).encode(anyString());
		assertThat(response.enabled()).isFalse();
	}

	@Test
	void shouldReplaceTheWholeRoleSet_whenUpdatingUser() {
		User existing = user(1L, "editor", "$2a$10$original", true);
		existing.getRoles().add(role(1L, "READER"));
		given(this.users.findById(1L)).willReturn(Optional.of(existing));
		given(this.users.existsByUsernameAndIdNot("editor", 1L)).willReturn(false);
		given(this.roles.resolve(List.of(2L))).willReturn(Set.of(role(2L, "ADMIN")));

		UserResponse response = this.service.update(1L, new UserUpdateRequest("editor", null, true, List.of(2L)));

		assertThat(response.roles()).containsExactly("ADMIN");
		assertThat(existing.getRoles()).extracting(Role::getName).containsExactly("ADMIN");
		then(this.users).should(never()).save(any());
	}

	@Test
	void shouldThrowConflict_whenUpdateCollidesWithAnotherUsername() {
		given(this.users.findById(1L)).willReturn(Optional.of(user(1L, "editor", "$2a$10$original", true)));
		given(this.users.existsByUsernameAndIdNot("admin", 1L)).willReturn(true);

		assertThatThrownBy(() -> this.service.update(1L, new UserUpdateRequest("admin", null, true, List.of())))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A user named 'admin' already exists");

		then(this.users).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownUser() {
		given(this.users.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, new UserUpdateRequest("admin", null, true, List.of())))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("User 99 not found");
	}

	@Test
	void shouldDelete_whenUserExists() {
		given(this.users.existsById(1L)).willReturn(true);

		this.service.delete(1L);

		then(this.users).should().deleteById(1L);
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownUser() {
		given(this.users.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("User 99 not found");

		then(this.users).should(never()).deleteById(anyLong());
	}

	private static Role role(long id, String name) {
		Role role = new Role(name, null);
		ReflectionTestUtils.setField(role, "id", id);
		return role;
	}

	private static User user(long id, String username, String passwordHash, boolean enabled) {
		User user = new User(username, passwordHash, enabled);
		ReflectionTestUtils.setField(user, "id", id);
		ReflectionTestUtils.setField(user, "createdAt", CREATED_AT);
		ReflectionTestUtils.setField(user, "updatedAt", UPDATED_AT);
		return user;
	}

}
