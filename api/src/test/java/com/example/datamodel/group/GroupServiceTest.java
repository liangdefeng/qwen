package com.example.datamodel.group;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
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
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleResolver;

/**
 * Service-layer unit test: no Spring context, collaborators are mocks.
 */
@ExtendWith(MockitoExtension.class)
class GroupServiceTest {

	private static final Pageable PAGEABLE = PageRequest.of(0, 20);

	@Mock
	private GroupRepository groups;

	@Mock
	private RoleResolver roles;

	private GroupService service;

	@BeforeEach
	void createService() {
		this.service = new GroupService(this.groups, this.roles);
	}

	@Test
	void shouldReturnMappedPage_whenListingGroups() {
		given(this.groups.findAll(PAGEABLE))
			.willReturn(new PageImpl<>(List.of(group(1L, "AUDITORS", "Read only", Set.of(readerRole())))));

		Page<GroupResponse> page = this.service.findAll(PAGEABLE);

		assertThat(page.getContent()).containsExactly(new GroupResponse(1L, "AUDITORS", "Read only",
				List.of("READER")));
	}

	@Test
	void shouldReturnGroup_whenIdExists() {
		given(this.groups.findById(1L))
			.willReturn(Optional.of(group(1L, "AUDITORS", "Read only", Set.of(readerRole()))));

		GroupResponse response = this.service.findById(1L);

		assertThat(response).isEqualTo(new GroupResponse(1L, "AUDITORS", "Read only", List.of("READER")));
	}

	@Test
	void shouldThrowNotFound_whenIdDoesNotExist() {
		given(this.groups.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.findById(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Group 99 not found");
	}

	@Test
	void shouldCreateGroupWithItsRoles_whenNameIsAvailable() {
		given(this.groups.existsByName("CATALOGUE_TEAM")).willReturn(false);
		given(this.roles.resolve(List.of(1L, 2L)))
			.willReturn(new LinkedHashSet<>(List.of(readerRole(), role(2L, "ADMIN"))));
		given(this.groups.save(any(Group.class))).willAnswer(invocation -> {
			Group toSave = invocation.getArgument(0);
			return group(7L, toSave.getName(), toSave.getDescription(), toSave.getRoles());
		});

		GroupResponse response = this.service
			.create(new GroupRequest("CATALOGUE_TEAM", "Works on the catalogue", List.of(1L, 2L)));

		assertThat(response).isEqualTo(
				new GroupResponse(7L, "CATALOGUE_TEAM", "Works on the catalogue", List.of("ADMIN", "READER")));
	}

	@Test
	void shouldThrowConflict_whenNameAlreadyExists() {
		given(this.groups.existsByName("AUDITORS")).willReturn(true);

		assertThatThrownBy(() -> this.service.create(new GroupRequest("AUDITORS", "duplicate", List.of())))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A group named 'AUDITORS' already exists");

		then(this.groups).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenCreatingGroupWithAnUnknownRole() {
		given(this.groups.existsByName("AUDITORS")).willReturn(false);
		given(this.roles.resolve(List.of(1L, 99L))).willThrow(new NotFoundException("Role", 99L));

		assertThatThrownBy(() -> this.service.create(new GroupRequest("AUDITORS", null, List.of(1L, 99L))))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");

		then(this.groups).should(never()).save(any());
	}

	@Test
	void shouldReplaceTheWholeRoleSet_whenUpdatingGroup() {
		Group existing = group(1L, "AUDITORS", "before", new LinkedHashSet<>(List.of(readerRole())));
		given(this.groups.findById(1L)).willReturn(Optional.of(existing));
		given(this.groups.existsByNameAndIdNot("SUPERVISORS", 1L)).willReturn(false);
		given(this.roles.resolve(List.of(2L))).willReturn(Set.of(role(2L, "ADMIN")));

		GroupResponse response = this.service.update(1L, new GroupRequest("SUPERVISORS", "after", List.of(2L)));

		assertThat(response).isEqualTo(new GroupResponse(1L, "SUPERVISORS", "after", List.of("ADMIN")));
		assertThat(existing.getRoles()).extracting(Role::getName).containsExactly("ADMIN");
		then(this.groups).should(never()).save(any());
	}

	@Test
	void shouldLeaveTheGroupUntouched_whenUpdateNamesAnUnknownRole() {
		Group existing = group(1L, "AUDITORS", "before", new LinkedHashSet<>(List.of(readerRole())));
		given(this.groups.findById(1L)).willReturn(Optional.of(existing));
		given(this.groups.existsByNameAndIdNot("SUPERVISORS", 1L)).willReturn(false);
		given(this.roles.resolve(List.of(99L))).willThrow(new NotFoundException("Role", 99L));

		assertThatThrownBy(() -> this.service.update(1L, new GroupRequest("SUPERVISORS", "after", List.of(99L))))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Role 99 not found");

		assertThat(existing.getName()).isEqualTo("AUDITORS");
		assertThat(existing.getRoles()).extracting(Role::getName).containsExactly("READER");
	}

	@Test
	void shouldThrowConflict_whenUpdateCollidesWithAnotherGroupName() {
		given(this.groups.findById(1L)).willReturn(Optional.of(group(1L, "AUDITORS", "before", Set.of())));
		given(this.groups.existsByNameAndIdNot("SUPERVISORS", 1L)).willReturn(true);

		assertThatThrownBy(() -> this.service.update(1L, new GroupRequest("SUPERVISORS", "after", List.of())))
			.isInstanceOf(ConflictException.class)
			.hasMessage("A group named 'SUPERVISORS' already exists");

		then(this.groups).should(never()).save(any());
	}

	@Test
	void shouldThrowNotFound_whenUpdatingUnknownGroup() {
		given(this.groups.findById(99L)).willReturn(Optional.empty());

		assertThatThrownBy(() -> this.service.update(99L, new GroupRequest("AUDITORS", null, List.of())))
			.isInstanceOf(NotFoundException.class)
			.hasMessage("Group 99 not found");
	}

	@Test
	void shouldDeleteWithoutFlushing_whenGroupExists() {
		given(this.groups.existsById(1L)).willReturn(true);

		this.service.delete(1L);

		then(this.groups).should().deleteById(1L);
		// Unlike RoleService and PermissionService there is nothing foreign-keying onto groups, so
		// no flush is needed to surface a constraint violation as a 409.
		then(this.groups).should(never()).flush();
	}

	@Test
	void shouldThrowNotFound_whenDeletingUnknownGroup() {
		given(this.groups.existsById(99L)).willReturn(false);

		assertThatThrownBy(() -> this.service.delete(99L)).isInstanceOf(NotFoundException.class)
			.hasMessage("Group 99 not found");

		then(this.groups).should(never()).deleteById(anyLong());
	}

	private static Role readerRole() {
		return role(1L, "READER");
	}

	private static Role role(long id, String name) {
		Role role = new Role(name, null);
		ReflectionTestUtils.setField(role, "id", id);
		return role;
	}

	private static Group group(long id, String name, String description, Set<Role> roles) {
		Group group = new Group(name, description);
		ReflectionTestUtils.setField(group, "id", id);
		group.getRoles().addAll(roles);
		return group;
	}

}
