package com.example.datamodel.user;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;
import com.example.datamodel.role.Role;
import com.example.datamodel.role.RoleRepository;

@Service
public class UserService {

	private final UserRepository users;

	private final RoleRepository roles;

	private final PasswordEncoder passwordEncoder;

	public UserService(UserRepository users, RoleRepository roles, PasswordEncoder passwordEncoder) {
		this.users = users;
		this.roles = roles;
		this.passwordEncoder = passwordEncoder;
	}

	@Transactional(readOnly = true)
	public Page<UserResponse> findAll(Pageable pageable) {
		return this.users.findAll(pageable).map(UserResponse::from);
	}

	@Transactional(readOnly = true)
	public UserResponse findById(Long id) {
		return this.users.findById(id).map(UserResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public UserResponse create(UserCreateRequest request) {
		if (this.users.existsByUsername(request.username())) {
			throw usernameTaken(request.username());
		}
		User user = new User(request.username(), this.passwordEncoder.encode(request.password()), request.enabled());
		user.getRoles().addAll(resolveRoles(request.roleIds()));
		return UserResponse.from(this.users.save(user));
	}

	@Transactional
	public UserResponse update(Long id, UserUpdateRequest request) {
		User user = this.users.findById(id).orElseThrow(() -> notFound(id));
		if (this.users.existsByUsernameAndIdNot(request.username(), id)) {
			throw usernameTaken(request.username());
		}
		// Resolved before anything is mutated, so an unknown role id leaves the user as it was.
		Set<Role> resolved = resolveRoles(request.roleIds());
		user.setUsername(request.username());
		// A null password means "leave the credential alone"; every other field is replaced.
		if (request.password() != null) {
			user.setPasswordHash(this.passwordEncoder.encode(request.password()));
		}
		user.setEnabled(request.enabled());
		user.getRoles().clear();
		user.getRoles().addAll(resolved);
		return UserResponse.from(user);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.users.existsById(id)) {
			throw notFound(id);
		}
		this.users.deleteById(id);
	}

	private Set<Role> resolveRoles(List<Long> roleIds) {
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

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("User", id);
	}

	private static ConflictException usernameTaken(String username) {
		return new ConflictException("A user named '%s' already exists".formatted(username));
	}

}
