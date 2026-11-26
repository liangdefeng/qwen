package com.example.datamodel.api;

import java.util.Locale;

import org.springframework.util.StringUtils;

/**
 * Shared by every list endpoint that accepts a {@code search} parameter.
 *
 * <p>An interface rather than a final class with a private constructor on purpose: a utility class
 * still gets a constructor, which JaCoCo counts as an uncoverable method under this project's 100%
 * gate, whereas an interface has none.
 */
public interface Search {

	/**
	 * Builds a case-insensitive {@code LIKE} pattern, or {@code null} when there is nothing to
	 * search for. {@code null} is what lets the queries use a single {@code :search is null or ...}
	 * predicate instead of the service choosing between two repository methods.
	 */
	static String likePattern(String term) {
		return StringUtils.hasText(term) ? "%" + term.toLowerCase(Locale.ROOT).trim() + "%" : null;
	}

}
