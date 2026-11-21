package com.example.datamodel.user;

import java.time.Instant;
import java.util.List;

import com.example.datamodel.role.Role;

/**
 * Response body for a user. There is deliberately no password field of any kind: the hash stays
 * inside the persistence layer.
 */
public record UserResponse(Long id, String username, boolean enabled, List<String> roles, Instant createdAt,
		Instant updatedAt) {

	static UserResponse from(User user) {
		List<String> names = user.getRoles().stream().map(Role::getName).sorted().toList();
		return new UserResponse(user.getId(), user.getUsername(), user.isEnabled(), names, user.getCreatedAt(),
				user.getUpdatedAt());
	}

}
