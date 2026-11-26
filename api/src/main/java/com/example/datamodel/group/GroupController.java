package com.example.datamodel.group;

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
@RequestMapping("/api/groups")
public class GroupController {

	private final GroupService groups;

	public GroupController(GroupService groups) {
		this.groups = groups;
	}

	@GetMapping
	public PagedModel<GroupResponse> findAll(@PageableDefault(size = 20, sort = "name") Pageable pageable) {
		return new PagedModel<>(this.groups.findAll(pageable));
	}

	@GetMapping("/{id}")
	public GroupResponse findById(@PathVariable Long id) {
		return this.groups.findById(id);
	}

	@PostMapping
	public ResponseEntity<GroupResponse> create(@Valid @RequestBody GroupRequest request) {
		GroupResponse created = this.groups.create(request);
		URI location = ServletUriComponentsBuilder.fromCurrentRequest()
			.path("/{id}")
			.buildAndExpand(created.id())
			.toUri();
		return ResponseEntity.created(location).body(created);
	}

	@PutMapping("/{id}")
	public GroupResponse update(@PathVariable Long id, @Valid @RequestBody GroupRequest request) {
		return this.groups.update(id, request);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) {
		this.groups.delete(id);
	}

}
