package com.example.datamodel.role;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.permission.Permission;
import com.example.datamodel.permission.PermissionRepository;

@Service
public class RoleService {

	private final RoleRepository roles;

	private final PermissionRepository permissions;

	public RoleService(RoleRepository roles, PermissionRepository permissions) {
		this.roles = roles;
		this.permissions = permissions;
	}

	@Transactional(readOnly = true)
	public Page<RoleResponse> findAll(Pageable pageable) {
		return this.roles.findAll(pageable).map(RoleResponse::from);
	}

	@Transactional(readOnly = true)
	public RoleResponse findById(Long id) {
		return this.roles.findById(id).map(RoleResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public RoleResponse create(RoleRequest request) {
		if (this.roles.existsByName(request.name())) {
			throw nameTaken(request.name());
		}
		Role role = new Role(request.name(), request.description());
		role.getPermissions().addAll(resolvePermissions(request.permissionIds()));
		return RoleResponse.from(this.roles.save(role));
	}

	@Transactional
	public RoleResponse update(Long id, RoleRequest request) {
		Role role = this.roles.findById(id).orElseThrow(() -> notFound(id));
		if (this.roles.existsByNameAndIdNot(request.name(), id)) {
			throw nameTaken(request.name());
		}
		// Resolved before anything is mutated, so an unknown permission id leaves the role as it
		// was rather than half-reassigned.
		Set<Permission> resolved = resolvePermissions(request.permissionIds());
		role.setName(request.name());
		role.setDescription(request.description());
		role.getPermissions().clear();
		role.getPermissions().addAll(resolved);
		return RoleResponse.from(role);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.roles.existsById(id)) {
			throw notFound(id);
		}
		this.roles.deleteById(id);
		// Flush inside the transaction so a foreign-key violation from the user_roles join table
		// is raised here and can be answered with 409, rather than at commit time once a 204 has
		// already been written to the response.
		this.roles.flush();
	}

	private Set<Permission> resolvePermissions(List<Long> permissionIds) {
		Map<Long, Permission> byId = new HashMap<>();
		for (Permission permission : this.permissions.findAllById(permissionIds)) {
			byId.put(permission.getId(), permission);
		}
		Set<Permission> resolved = new LinkedHashSet<>();
		for (Long permissionId : permissionIds) {
			Permission permission = byId.get(permissionId);
			if (permission == null) {
				throw new NotFoundException("Permission", permissionId);
			}
			resolved.add(permission);
		}
		return resolved;
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Role", id);
	}

	private static ConflictException nameTaken(String name) {
		return new ConflictException("A role named '%s' already exists".formatted(name));
	}

}
