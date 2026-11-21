package com.example.datamodel.role;

import java.util.List;

import com.example.datamodel.permission.Permission;

/**
 * Response body for a role. Permissions are flattened to their names, sorted, so a client can
 * render a role without a second round trip and without depending on join-table ordering.
 */
public record RoleResponse(Long id, String name, String description, List<String> permissions) {

	static RoleResponse from(Role role) {
		List<String> names = role.getPermissions().stream().map(Permission::getName).sorted().toList();
		return new RoleResponse(role.getId(), role.getName(), role.getDescription(), names);
	}

}
