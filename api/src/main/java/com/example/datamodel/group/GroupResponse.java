package com.example.datamodel.group;

import java.util.List;

import com.example.datamodel.role.Role;

/**
 * Response body for a group. Roles are flattened to their names, sorted, so a client can render a
 * group without a second round trip and without depending on join-table ordering.
 */
public record GroupResponse(Long id, String name, String description, List<String> roles) {

	static GroupResponse from(Group group) {
		List<String> names = group.getRoles().stream().map(Role::getName).sorted().toList();
		return new GroupResponse(group.getId(), group.getName(), group.getDescription(), names);
	}

}
