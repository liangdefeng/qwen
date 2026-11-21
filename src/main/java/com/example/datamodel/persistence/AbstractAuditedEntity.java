package com.example.datamodel.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

/**
 * Adds insert/update timestamps to {@link AbstractEntity} for entities that track when they changed.
 *
 * <p>Unlike a plain accessor, the {@code @PrePersist}/{@code @PreUpdate} pair is behaviour: both
 * columns are {@code not null}, so an entity that forgot the callback would fail on insert rather
 * than degrade quietly. Keeping it in one place means it cannot be half-copied.
 *
 * <p>Note these callbacks only fire on an actual flush — an {@code @Transactional} test that rolls
 * back without flushing will never run {@code onPreUpdate}.
 */
@MappedSuperclass
public abstract class AbstractAuditedEntity extends AbstractEntity {

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private Instant updatedAt;

	@PrePersist
	protected void onPrePersist() {
		Instant now = Instant.now();
		this.createdAt = now;
		this.updatedAt = now;
	}

	@PreUpdate
	protected void onPreUpdate() {
		this.updatedAt = Instant.now();
	}

	public Instant getCreatedAt() {
		return this.createdAt;
	}

	public Instant getUpdatedAt() {
		return this.updatedAt;
	}

}
