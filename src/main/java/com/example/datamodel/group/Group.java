package com.example.datamodel.group;

import java.util.LinkedHashSet;
import java.util.Set;

import com.example.datamodel.persistence.AbstractEntity;
import com.example.datamodel.role.Role;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;

/**
 * A named bundle of roles, such as {@code CATALOGUE_TEAM}. Many-to-many in both directions: a group
 * holds several roles, and one role can belong to several groups.
 *
 * <p>The table is named {@code groups} rather than {@code group} because {@code GROUP} is a reserved
 * word in both H2 and PostgreSQL — verified by issuing the DDL against each.
 */
@Entity
@Table(name = "groups")
public class Group extends AbstractEntity {

	@Column(nullable = false, length = 100, unique = true)
	private String name;

	@Column(length = 500)
	private String description;

	@ManyToMany(fetch = FetchType.LAZY)
	@JoinTable(name = "group_roles", joinColumns = @JoinColumn(name = "group_id", nullable = false),
			inverseJoinColumns = @JoinColumn(name = "role_id", nullable = false))
	private Set<Role> roles = new LinkedHashSet<>();

	protected Group() {
	}

	public Group(String name, String description) {
		this.name = name;
		this.description = description;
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

	public Set<Role> getRoles() {
		return this.roles;
	}

}
