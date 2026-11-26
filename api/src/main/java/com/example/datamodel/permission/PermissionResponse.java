package com.example.datamodel.permission;

/**
 * Response body for a permission. A record mapped from the entity so that persistence state is
 * never serialized directly.
 */
public record PermissionResponse(Long id, String name, String description) {

	static PermissionResponse from(Permission permission) {
		return new PermissionResponse(permission.getId(), permission.getName(), permission.getDescription());
	}

}
