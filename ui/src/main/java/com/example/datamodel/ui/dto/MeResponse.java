package com.example.datamodel.ui.dto;

import java.util.List;

/**
 * The console's own copy of {@code GET /api/me}. See {@link CategoryResponse} for why these are
 * duplicated rather than shared with the api module.
 */
public record MeResponse(String username, List<String> authorities) {

}
