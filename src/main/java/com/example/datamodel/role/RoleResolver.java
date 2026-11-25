package com.example.datamodel.role;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.example.datamodel.api.NotFoundException;

/**
 * Turns a list of role ids into the matching entities, for the aggregates that reference roles
 * ({@code user} and {@code group}).
 *
 * <p>Exists because both callers needed exactly this, and two byte-identical copies of it were
 * enough to push the project over SonarQube's duplication threshold. The lookup preserves the order
 * the caller asked for and de-duplicates repeated ids, and a missing id names that id in the 404
 * rather than reporting the whole batch.
 *
 * <p>Not annotated {@code @Transactional}: it always runs inside the calling service's transaction.
 */
@Component
public class RoleResolver {

	private final RoleRepository roles;

	public RoleResolver(RoleRepository roles) {
		this.roles = roles;
	}

	public Set<Role> resolve(List<Long> roleIds) {
		Map<Long, Role> byId = new HashMap<>();
		for (Role role : this.roles.findAllById(roleIds)) {
			byId.put(role.getId(), role);
		}
		Set<Role> resolved = new LinkedHashSet<>();
		for (Long roleId : roleIds) {
			Role role = byId.get(roleId);
			if (role == null) {
				throw new NotFoundException("Role", roleId);
			}
			resolved.add(role);
		}
		return resolved;
	}

}
