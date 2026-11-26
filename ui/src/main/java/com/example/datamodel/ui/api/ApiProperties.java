package com.example.datamodel.ui.api;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The service account the UI uses to call the REST API.
 *
 * <p>The UI and the API are the same application but two separate security chains: the UI is
 * session-based, the API is stateless HTTP Basic, and a session cookie is deliberately not accepted
 * by the API. Something therefore has to supply Basic credentials, and it cannot be the logged-in
 * user's password — the UI only ever holds its BCrypt hash. A dedicated account avoids storing
 * plaintext user passwords in the session.
 *
 * <p><b>Consequence to keep in mind:</b> the API sees one identity for every UI action, so its
 * per-user permission matrix does not constrain what an individual UI user may do. That control has
 * to be applied in the UI itself, with {@code @RolesAllowed} on each view.
 */
@ConfigurationProperties(prefix = "app.api")
public record ApiProperties(String baseUrl, String username, String password) {

}
