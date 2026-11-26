package com.example.datamodel.permission;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.datamodel.api.ConflictException;
import com.example.datamodel.api.NotFoundException;

@Service
public class PermissionService {

	private final PermissionRepository permissions;

	public PermissionService(PermissionRepository permissions) {
		this.permissions = permissions;
	}

	@Transactional(readOnly = true)
	public Page<PermissionResponse> findAll(Pageable pageable) {
		return this.permissions.findAll(pageable).map(PermissionResponse::from);
	}

	@Transactional(readOnly = true)
	public PermissionResponse findById(Long id) {
		return this.permissions.findById(id).map(PermissionResponse::from).orElseThrow(() -> notFound(id));
	}

	@Transactional
	public PermissionResponse create(PermissionRequest request) {
		if (this.permissions.existsByName(request.name())) {
			throw nameTaken(request.name());
		}
		Permission saved = this.permissions.save(new Permission(request.name(), request.description()));
		return PermissionResponse.from(saved);
	}

	@Transactional
	public PermissionResponse update(Long id, PermissionRequest request) {
		Permission permission = this.permissions.findById(id).orElseThrow(() -> notFound(id));
		if (this.permissions.existsByNameAndIdNot(request.name(), id)) {
			throw nameTaken(request.name());
		}
		permission.setName(request.name());
		permission.setDescription(request.description());
		return PermissionResponse.from(permission);
	}

	@Transactional
	public void delete(Long id) {
		if (!this.permissions.existsById(id)) {
			throw notFound(id);
		}
		this.permissions.deleteById(id);
		// Flush inside the transaction so a foreign-key violation from the role_permissions join
		// table is raised here and can be answered with 409, rather than at commit time once a 204
		// has already been written to the response.
		this.permissions.flush();
	}

	private static NotFoundException notFound(Long id) {
		return new NotFoundException("Permission", id);
	}

	private static ConflictException nameTaken(String name) {
		return new ConflictException("A permission named '%s' already exists".formatted(name));
	}

}
