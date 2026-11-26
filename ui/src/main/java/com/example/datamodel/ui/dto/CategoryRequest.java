package com.example.datamodel.ui.dto;

/**
 * The console's own copy of the API's create/update request body for a category. See
 * {@link CategoryResponse} for why these are duplicated rather than shared.
 *
 * <p>No Bean Validation annotations here: the API validates at its own boundary and answers with a
 * problem document, which the console surfaces to the user as-is. Validating twice would only mean
 * two places to keep in step.
 */
public record CategoryRequest(String name, String description) {

}
