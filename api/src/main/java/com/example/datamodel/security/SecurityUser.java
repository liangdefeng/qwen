package com.example.datamodel.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.example.datamodel.permission.Permission;
import com.example.datamodel.role.Role;
import com.example.datamodel.user.User;

/**
 * Adapts the {@code user} aggregate to Spring Security's {@link UserDetails}.
 *
 * <p>Authorities are the union of everything reachable from the user's roles: each permission name
 * as-is ({@code product:write}) so {@code hasAuthority} works, plus each role name with the
 * {@code ROLE_} prefix so {@code hasRole} works too. Duplicates collapse — two roles granting the
 * same permission must not produce two authorities.
 */
public record SecurityUser(Long id, String username, String passwordHash, boolean enabled,
		List<String> authorityNames) implements UserDetails {

	static SecurityUser from(User user) {
		List<String> names = new ArrayList<>();
		for (Role role : user.getRoles()) {
			names.add("ROLE_" + role.getName());
			for (Permission permission : role.getPermissions()) {
				names.add(permission.getName());
			}
		}
		return new SecurityUser(user.getId(), user.getUsername(), user.getPasswordHash(), user.isEnabled(),
				names.stream().distinct().sorted().toList());
	}

	@Override
	public Collection<? extends GrantedAuthority> getAuthorities() {
		return this.authorityNames.stream().map(SimpleGrantedAuthority::new).toList();
	}

	@Override
	public String getPassword() {
		return this.passwordHash;
	}

	@Override
	public String getUsername() {
		return this.username;
	}

	@Override
	public boolean isEnabled() {
		return this.enabled;
	}

}
