package com.example.datamodel.group;

import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleResolver;

@Service
public class GroupService {

	private final GroupRepository groups;

	private final RoleResolver roles;

	public GroupService(GroupRepository groups, RoleResolver roles) {
		this.groups = groups;
		this.roles = roles;
	}

	@Transactional(readOnly = true)
	public Page<GroupResponse> findAll(Pageable pageable) {
		return this.groups.findAll(pageable).map(GroupResponse::from);
	}

	@Transactional(readOnly = true)
	public GroupResponse findById(Long id) {
		return this.groups.findById(id).map(GroupResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public GroupResponse create(GroupRequest request) {
		if (this.groups.existsByName(request.name())) {
			throw nameTaken(request.name());
		}
		Group group = new Group(request.name(), request.description());
		group.getRoles().addAll(this.roles.resolve(request.roleIds()));
		return GroupResponse.from(this.groups.save(group));
	}

	@Transactional
	public GroupResponse update(Long id, GroupRequest request) {
		Group group = this.groups.findById(id).orElseThrow(() -> notFound(id));
		if (this.groups.existsByNameAndIdNot(request.name(), id)) {
			throw nameTaken(request.name());
		}
		// Resolved before anything is mutated, so an unknown role id leaves the group as it was
		// rather than half-reassigned.
		Set<Role> resolved = this.roles.resolve(request.roleIds());
		group.setName(request.name());
		group.setDescription(request.description());
		group.getRoles().clear();
		group.getRoles().addAll(resolved);
		return GroupResponse.from(group);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.groups.existsById(id)) {
			throw notFound(id);
		}
		// No flush here, unlike RoleService and PermissionService: this aggregate owns group_roles
		// and nothing foreign-keys onto groups, so the delete cannot raise a constraint violation
		// after a 204 has already been written.
		this.groups.deleteById(id);
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Group", id);
	}

	private static ConflictException nameTaken(String name) {
		return new ConflictException("A group named '%s' already exists".formatted(name));
	}

}
