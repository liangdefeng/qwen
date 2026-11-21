package com.example.datamodel.role;

import java.util.LinkedHashSet;
import java.util.Set;

import com.example.datamodel.permission.Permission;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

/**
 * A named bundle of permissions, such as {@code ADMIN} or {@code CATALOGUE_EDITOR}. Users are
 * granted roles rather than permissions directly, so access can be changed in one place.
 */
@Entity
@Table(name = "roles")
public class Role {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 50, unique = true)
	private String name;

	@Column(length = 500)
	private String description;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(name = "role_permissions", joinColumns = @JoinColumn(name = "role_id", nullable = false),
			inverseJoinColumns = @JoinColumn(name = "permission_id", nullable = false))
	private Set<Permission> permissions = new LinkedHashSet<>();

	protected Role() {
	}

	public Role(String name, String description) {
		this.name = name;
		this.description = description;
	}

	public Long getId() {
		return this.id;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getDescription() {
		return this.description;
	}

	public void setDescription(String description) {
		this.description = description;
	}

	public Set<Permission> getPermissions() {
		return this.permissions;
	}

}
