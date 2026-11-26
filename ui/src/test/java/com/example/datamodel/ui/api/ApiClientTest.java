package com.example.datamodel.ui.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.example.datamodel.ui.dto.CategoryRequest;
import com.example.datamodel.ui.dto.CategoryResponse;
import com.example.datamodel.ui.dto.MeResponse;

/**
 * Drives {@link ApiClient} against a mock HTTP server, so the wire format — query parameters,
 * Basic credentials, the paged envelope, and the mapping of an error status to
 * {@link ApiCallException} — is asserted rather than assumed.
 */
class ApiClientTest {

	private static final String BASE_URL = "http://api.test";

	private static final String PAGE_OF_ONE = """
			{"content":[{"id":1,"name":"Hardware","description":"Devices"}],
			 "page":{"size":20,"number":0,"totalElements":1,"totalPages":1}}
			""";

	private MockRestServiceServer server;

	private ApiClient client;

	@BeforeEach
	void createClient() {
		RestClient.Builder builder = RestClient.builder();
		this.server = MockRestServiceServer.bindTo(builder).build();
		this.client = new ApiClient(new ApiProperties(BASE_URL, "ui-service", "secret"), builder);
	}

	@Test
	void shouldSendBasicCredentialsAndUnwrapThePage_whenListingWithASearchTerm() {
		this.server.expect(requestTo(BASE_URL + "/api/categories?search=hard"))
			.andExpect(method(HttpMethod.GET))
			.andExpect(header("Authorization", basic("ui-service:secret")))
			.andRespond(withSuccess(PAGE_OF_ONE, MediaType.APPLICATION_JSON));

		List<CategoryResponse> found = this.client.findAll("/api/categories", "hard", CategoryResponse.class);

		assertThat(found).containsExactly(new CategoryResponse(1L, "Hardware", "Devices"));
		this.server.verify();
	}

	@Test
	void shouldOmitTheSearchParameter_whenTheSearchTermIsBlank() {
		this.server.expect(requestTo(BASE_URL + "/api/categories"))
			.andRespond(withSuccess(PAGE_OF_ONE, MediaType.APPLICATION_JSON));

		assertThat(this.client.findAll("/api/categories", "   ", CategoryResponse.class)).hasSize(1);
		this.server.verify();
	}

	@Test
	void shouldPostTheRequestBodyAndReturnTheCreatedEntity_whenCreating() {
		this.server.expect(requestTo(BASE_URL + "/api/categories"))
			.andExpect(method(HttpMethod.POST))
			.andExpect(jsonPath("$.name").value("Hardware"))
			.andRespond(withSuccess("""
					{"id":7,"name":"Hardware","description":"Devices"}
					""", MediaType.APPLICATION_JSON));

		CategoryResponse created = this.client.create("/api/categories", new CategoryRequest("Hardware", "Devices"),
				CategoryResponse.class);

		assertThat(created).isEqualTo(new CategoryResponse(7L, "Hardware", "Devices"));
		this.server.verify();
	}

	@Test
	void shouldPutToTheResourcePath_whenUpdating() {
		this.server.expect(requestTo(BASE_URL + "/api/categories/7"))
			.andExpect(method(HttpMethod.PUT))
			.andExpect(jsonPath("$.name").value("Renamed"))
			.andRespond(withSuccess("""
					{"id":7,"name":"Renamed","description":null}
					""", MediaType.APPLICATION_JSON));

		CategoryResponse updated = this.client.update("/api/categories", 7L, new CategoryRequest("Renamed", null),
				CategoryResponse.class);

		assertThat(updated.name()).isEqualTo("Renamed");
		this.server.verify();
	}

	@Test
	void shouldIssueADeleteAgainstTheResourcePath_whenDeleting() {
		this.server.expect(requestTo(BASE_URL + "/api/categories/7"))
			.andExpect(method(HttpMethod.DELETE))
			.andRespond(withStatus(HttpStatus.NO_CONTENT));

		this.client.delete("/api/categories", 7L);

		this.server.verify();
	}

	@Test
	void shouldRaiseApiCallExceptionCarryingTheProblemDetail_whenTheApiAnswersWithAnError() {
		this.server.expect(requestTo(BASE_URL + "/api/categories"))
			.andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
				.body("""
						{"title":"Conflict","status":409,"detail":"A category named 'Hardware' already exists"}
						"""));

		assertThatThrownBy(() -> this.client.findAll("/api/categories", null, CategoryResponse.class))
			.isInstanceOf(ApiCallException.class)
			.hasMessageContaining("A category named 'Hardware' already exists")
			// The status is what lets a view tell "you may not do this" from "that clashes".
			.satisfies((ex) -> assertThat(((ApiCallException) ex).getStatus()).isEqualTo(409));
	}

	@Test
	void shouldSendTheSubmittedCredentialsNotTheServiceAccount_whenAuthenticating() {
		this.server.expect(requestTo(BASE_URL + "/api/me"))
			.andExpect(method(HttpMethod.GET))
			// The whole point: the login check uses the human's credentials, not the console's.
			.andExpect(header("Authorization", basic("admin:admin-password")))
			.andRespond(withSuccess("""
					{"username":"admin","authorities":["ROLE_ADMIN","category:read"]}
					""", MediaType.APPLICATION_JSON));

		MeResponse me = this.client.authenticate("admin", "admin-password");

		assertThat(me.username()).isEqualTo("admin");
		assertThat(me.authorities()).containsExactly("ROLE_ADMIN", "category:read");
		this.server.verify();
	}

	private static String basic(String credentials) {
		return "Basic " + Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));
	}

}
