package com.example.datamodel.permission;

import java.net.URI;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/permissions")
public class PermissionController {

	private final PermissionService permissions;

	public PermissionController(PermissionService permissions) {
		this.permissions = permissions;
	}

	@GetMapping
	public PagedModel<PermissionResponse> findAll(@PageableDefault(size = 20, sort = "name") Pageable pageable) {
		return new PagedModel<>(this.permissions.findAll(pageable));
	}

	@GetMapping("/{id}")
	public PermissionResponse findById(@PathVariable Long id) {
		return this.permissions.findById(id);
	}

	@PostMapping
	public ResponseEntity<PermissionResponse> create(@Valid @RequestBody PermissionRequest request) {
		PermissionResponse created = this.permissions.create(request);
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
			.path("/{id}")
			.buildAndExpand(created.id())
			.toUri();
		return ResponseEntity.created(location).body(created);
	}

	@PutMapping("/{id}")
	public PermissionResponse update(@PathVariable Long id, @Valid @RequestBody PermissionRequest request) {
		return this.permissions.update(id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) {
		this.permissions.delete(id);
	}

}
