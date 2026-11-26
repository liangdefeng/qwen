package com.example.datamodel.ui.api;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.ResolvableType;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import com.example.datamodel.ui.dto.MeResponse;

/**
 * The single HTTP client every view talks to the REST API through.
 *
 * <p>The pages deliberately do not call the services in-process: going over HTTP means they exercise
 * the same controllers, boundary validation, permission matrix and problem documents as any external
 * client, so a bug in the API shows up in the UI rather than being hidden by an in-JVM shortcut.
 */
@Component
public class ApiClient {

	private final RestClient restClient;

	public ApiClient(ApiProperties properties, RestClient.Builder builder) {
		this.restClient = builder.baseUrl(properties.baseUrl())
			.defaultHeaders((headers) -> headers.setBasicAuth(properties.username(), properties.password()))
			// One place turns a non-2xx answer into an ApiCallException, so no method here needs
			// its own try/catch and the UI can show the server's own explanation.
			.defaultStatusHandler(HttpStatusCode::isError, (request, response) -> {
				throw new ApiCallException(response.getStatusCode().value(),
						new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8));
			})
			.build();
	}

	/**
	 * Lists a resource, optionally filtered. The {@code search} parameter is omitted entirely when
	 * there is nothing to search for, rather than sent empty.
	 */
	public <T> List<T> findAll(String path, String search, Class<T> itemType) {
		ApiPage<T> page = this.restClient.get()
			.uri((builder) -> {
				builder.path(path);
				if (StringUtils.hasText(search)) {
					builder.queryParam("search", search);
				}
				return builder.build();
			})
			.retrieve()
			.body(pageType(itemType));
		return page.content();
	}

	public <T> T create(String path, Object request, Class<T> responseType) {
		return this.restClient.post().uri(path).body(request).retrieve().body(responseType);
	}

	public <T> T update(String path, Long id, Object request, Class<T> responseType) {
		return this.restClient.put().uri(path + "/{id}", id).body(request).retrieve().body(responseType);
	}

	public void delete(String path, Long id) {
		this.restClient.delete().uri(path + "/{id}", id).retrieve().toBodilessEntity();
	}

	/**
	 * Verifies a username and password against {@code GET /api/me} and returns what the API says
	 * that user may do. The credentials are used for this one call and are not retained.
	 *
	 * <p>The per-request Basic header replaces the service account's default, so this checks the
	 * human at the keyboard rather than the console's own account.
	 */
	public MeResponse authenticate(String username, String password) {
		return this.restClient.get()
			.uri("/api/me")
			.headers((headers) -> headers.setBasicAuth(username, password))
			.retrieve()
			.body(MeResponse.class);
	}

	private static <T> ParameterizedTypeReference<ApiPage<T>> pageType(Class<T> itemType) {
		return ParameterizedTypeReference.forType(ResolvableType.forClassWithGenerics(ApiPage.class, itemType).getType());
	}

}
