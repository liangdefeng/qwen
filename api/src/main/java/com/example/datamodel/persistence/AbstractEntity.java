package com.example.datamodel.persistence;

import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;

/**
 * Surrogate identity shared by every aggregate root.
 *
 * <p>Extracted because the same {@code @Id} plus identity-generation block was otherwise repeated
 * verbatim in all five entities. The subclasses stay self-contained; this holds only the one thing
 * that genuinely has to be identical everywhere.
 */
@MappedSuperclass
public abstract class AbstractEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	public Long getId() {
		return this.id;
	}

}
