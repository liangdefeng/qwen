package com.example.datamodel.role;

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
@RequestMapping("/api/roles")
public class RoleController {

	private final RoleService roles;

	public RoleController(RoleService roles) {
		this.roles = roles;
	}

	@GetMapping
	public PagedModel<RoleResponse> findAll(@PageableDefault(size = 20, sort = "name") Pageable pageable) {
		return new PagedModel<>(this.roles.findAll(pageable));
	}

	@GetMapping("/{id}")
	public RoleResponse findById(@PathVariable Long id) {
		return this.roles.findById(id);
	}

	@PostMapping
	public ResponseEntity<RoleResponse> create(@Valid @RequestBody RoleRequest request) {
		RoleResponse created = this.roles.create(request);
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
			.path("/{id}")
			.buildAndExpand(created.id())
			.toUri();
		return ResponseEntity.created(location).body(created);
	}

	@PutMapping("/{id}")
	public RoleResponse update(@PathVariable Long id, @Valid @RequestBody RoleRequest request) {
		return this.roles.update(id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) {
		this.roles.delete(id);
	}

}
