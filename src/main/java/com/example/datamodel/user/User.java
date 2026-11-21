package com.example.datamodel.user;

import java.util.LinkedHashSet;
import java.util.Set;

import com.example.datamodel.persistence.AbstractAuditedEntity;
import com.example.datamodel.role.Role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

/**
 * An account that can authenticate. Holds a BCrypt hash rather than a password, and the roles that
 * decide what it may do.
 *
 * <p>The hash is write-only from the API's point of view: nothing in this package exposes it in a
 * response, and {@link UserResponse} deliberately has no field for it.
 */
@Entity
@Table(name = "users")
public class User extends AbstractAuditedEntity {

	@Column(nullable = false, length = 100, unique = true)
	private String username;

	@Column(nullable = false, length = 100)
	private String passwordHash;

	@Column(nullable = false)
	private boolean enabled;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(name = "user_roles", joinColumns = @JoinColumn(name = "user_id", nullable = false),
			inverseJoinColumns = @JoinColumn(name = "role_id", nullable = false))
	private Set<Role> roles = new LinkedHashSet<>();

	protected User() {
	}

	public User(String username, String passwordHash, boolean enabled) {
		this.username = username;
		this.passwordHash = passwordHash;
		this.enabled = enabled;
	}

	public String getUsername() {
		return this.username;
	}

	public void setUsername(String username) {
		this.username = username;
	}

	public String getPasswordHash() {
		return this.passwordHash;
	}

	public void setPasswordHash(String passwordHash) {
		this.passwordHash = passwordHash;
	}

	public boolean isEnabled() {
		return this.enabled;
	}

	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
	}

	public Set<Role> getRoles() {
		return this.roles;
	}

}
