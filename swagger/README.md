# `swagger/` — the generated OpenAPI document

`openapi.yaml` is an **OpenAPI 3.1.0** description of the `api` module's REST surface: **18 paths,
41 operations, 33 component schemas**, with every operationId unique. It is a generated artifact,
checked in so clients and reviewers can read the contract without running anything.

> **The `api` build carries no OpenAPI dependency.** This document was produced by adding
> `springdoc-openapi-starter-webmvc-api` temporarily, generating, and then removing it again.
> Nothing in `api/pom.xml` or `api/src` refers to springdoc or Swagger, and the 100% coverage gate
> is unaffected. See [Regenerating](#regenerating).

## How each part came to be

| Part | Source |
| --- | --- |
| Paths, methods, parameters, request and response schemas | **springdoc**, read off the controllers and records. This is the part genuinely worth generating — 41 operations transcribed by hand would drift. |
| `info`, `servers`, tags, operationIds | Enrichment. Unenriched, springdoc emits `title: OpenAPI definition`, `version: v0`, `servers: http://localhost:8081`, tags like `user-controller`, and operationIds like `findById_3` whose numbering depends on scan order. |
| `securitySchemes.basicAuth` and the global `security` requirement | Enrichment, and the most important correction: springdoc does not read `SecurityConfig`, so the raw spec described an **open** API. Every `/api/**` call in fact requires HTTP Basic — verified while generating, `/v3/api-docs.yaml` itself returns 401 without credentials. |
| 400 / 401 / 403 / 404 / 409 responses | Enrichment, from the matrix below. |

`servers` is the relative URL `/`, so the document is not pinned to the port it happened to be
generated on.

## The error matrix

Every rule below was read off the code rather than off prose documentation, then asserted
programmatically against the finished document (41 operations, 0 deviations).

| Status | Applied to | Source of truth |
| --- | --- | --- |
| 401 | every operation | `SecurityConfig`: `anyRequest().authenticated()` |
| 403 | every operation **except** `GET /api/me` | the per-resource permission rules; `/api/me` requires authentication only, so no permission can be lacking |
| 400 | every POST and PUT | `@Valid` on the request record at the controller boundary |
| 404 | every operation addressing a `/{id}`; plus POST/PUT for `products`, `roles`, `users`, `groups`, `orders` | `findById(...).orElseThrow(notFound)`, and the referenced-entity lookups — `categoryId`, `permissionIds`, `roleIds`, and an order's `customerId` / `productId` |
| 409 | every POST and PUT; plus DELETE for `categories`, `products`, `customers`, `roles`, `permissions`, `orders` | uniqueness pre-checks (`existsBy…` / `existsBy…AndIdNot`) for the catalogue aggregates; insufficient stock when placing an order; an illegal status transition; and `OrderService.delete` refusing anything not `CANCELLED` |

Three cases need spelling out because they do not follow the shape of the others:

- `PUT /api/orders/{id}/status` is a sub-resource rather than an item path, so the generator matches
  `contains("/{id}")` instead of `endsWith`. With `endsWith` it would silently lose its 404. Its 409
  is the illegal-transition rejection, not a uniqueness clash, and it is the only operation whose
  `operationId` is not a plain CRUD verb (`changeOrderStatus`).
- An order's 409-on-delete is a **state** rule, not a foreign-key one: deleting a `CANCELLED` order
  returns 204 and anything else is 409, because a paid or shipped order is a financial record.
- `POST /api/orders` can 409 for insufficient stock, which no other POST can.

`categories` and `permissions` POST/PUT have no referenced-entity lookup, so they get no 404.
Only `users` and `groups` deletes get no 409: nothing foreign-keys onto those tables, and no state
rule applies to them. Every other delete can conflict.

`products` and `customers` only joined that set when the order aggregate gave `order_items` a
`product_id` and `orders` a `customer_id`. This document was generated once **before** that change
and shipped with both paths missing their 409 — a reminder that a delete-conflict list like this one
is derived, not discovered, and has to be re-derived from the services whenever a foreign key is
added.

**401 and 403 carry no body.** The security filter chain produces them before the DispatcherServlet,
so `ApiExceptionHandler` never sees them; 401 adds a `WWW-Authenticate: Basic` challenge. The
remaining errors are RFC 9457 problem documents (`ProblemDetail`), and 400 adds an `errors` object
keyed by field name (`ValidationProblem`).

## Regenerating

The dependency and the enrichment are both temporary, so regeneration is four steps.

1. Add to `api/pom.xml`. Boot's BOM does **not** manage springdoc, so the version must be pinned.
   The 3.x line is the Spring Boot 4 one — 3.2.1 depends on `spring-boot-webmvc` and
   `spring-boot-web-server`, which are Boot 4 artifact names; 2.x is for Boot 3. It pulls in only
   `springdoc-openapi-starter-common` and `swagger-core`/`-annotations`/`-models`: no Actuator, no
   Swagger UI, no webjars.

   ```xml
   <dependency>
       <groupId>org.springdoc</groupId>
       <artifactId>springdoc-openapi-starter-webmvc-api</artifactId>
       <version>3.2.1</version>
   </dependency>
   ```

2. Drop the class below into `api/src/main/java/com/example/datamodel/api/`. Two API details that
   are easy to get wrong: `Operation` in swagger-models 3.0.0 has **no** `addResponsesItem` — use
   `operation.getResponses().addApiResponse(...)`, since `ApiResponses` extends `LinkedHashMap`;
   and OpenAPI 3.1 output needs the property below rather than being the default.

3. Run and fetch. Port 8080 is permanently occupied on this machine, and the spec endpoint is
   itself authenticated:

   ```bash
   ./mvnw -pl api spring-boot:run \
       -Dspring-boot.run.arguments="--server.port=8081 --springdoc.api-docs.version=openapi_3_1"
   curl -u admin:admin-password http://localhost:8081/v3/api-docs.yaml > swagger/openapi.yaml
   ```

4. **Delete the class and revert `api/pom.xml`**, then run `./mvnw clean verify`. Leaving either
   behind adds a permanent dependency and an uncovered class, which fails the gate.

### `OpenApiSpecConfig.java`

```java
package com.example.datamodel.api;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;

/**
 * TEMPORARY - exists only to enrich swagger/openapi.yaml during generation. Delete with the
 * springdoc dependency once the document has been written out.
 *
 * <p>springdoc derives the paths, parameters and schemas from the code, which is the part worth
 * generating. Everything here is what it cannot know: the document metadata, the HTTP Basic scheme
 * that SecurityConfig enforces, readable tag and operationId names, and the error responses raised
 * by ApiExceptionHandler and the security filter chain.
 *
 * <p>The error matrix below is read off the code, not off the prose documentation: 409-on-write for
 * the catalogue aggregates because each service pre-checks existsBy...(AndIdNot), and for POST
 * /api/orders because of the stock check; 409-on-delete for categories, products, customers, roles
 * and permissions because something foreign-keys onto them, and for orders because OrderService.delete
 * refuses anything not CANCELLED; 404 on writes for the five aggregates whose request carries another
 * entity's id.
 */
@Configuration
public class OpenApiSpecConfig {

	private static final Map<String, String> SINGULAR = Map.of("categories", "Category", "products", "Product",
			"customers", "Customer", "orders", "Order", "permissions", "Permission", "roles", "Role", "groups",
			"Group", "users", "User");

	// Deleting these can 409. Five are foreign-key cases: categories (products point at them),
	// products (order_items do), customers (orders do), roles (user_roles do) and permissions
	// (role_permissions do). Orders differ - OrderService refuses to delete anything not CANCELLED,
	// because a paid or shipped order is a financial record. Groups and users are absent because
	// nothing references those tables.
	private static final Set<String> DELETE_CAN_CONFLICT = Set.of("categories", "products", "customers", "roles",
			"permissions", "orders");

	// Their create/update request carries another entity's id, which 404s when unknown.
	private static final Set<String> WRITE_CAN_404 = Set.of("products", "roles", "users", "groups", "orders");

	private static final String PROBLEM = "application/problem+json";

	@Bean
	OpenApiCustomizer dataModelApiSpec() {
		return (openApi) -> {
			openApi.info(new Info().title("data-model-api")
				.version("0.0.1-SNAPSHOT")
				.description("""
						JPA data models exposed over REST. Every `/api/**` endpoint requires stateless HTTP
						Basic credentials checked against the `users` table, and is then authorized by the
						permission names the caller's roles grant. There is no session, no cookie and no CSRF
						token; each request carries its own credentials.

						List endpoints return a Spring Data `PagedModel` envelope and accept `page` (0-based),
						`size` and `sort=property,asc|desc`. Errors the application raises are RFC 9457 problem
						documents. 401 and 403 are the exception: the security filter chain produces them
						before the DispatcherServlet, so they carry an empty body."""));
			// Relative, so the document is not pinned to the port it happened to be generated on.
			openApi.servers(List.of(new Server().url("/").description("This server")));

			Components components = (openApi.getComponents() == null) ? new Components() : openApi.getComponents();
			components.addSecuritySchemes("basicAuth", new SecurityScheme().type(SecurityScheme.Type.HTTP)
				.scheme("basic")
				.description("HTTP Basic against BCrypt hashes in the `users` table. A disabled account is "
						+ "rejected before its password is compared."));
			components.addSchemas("ProblemDetail", problemSchema(false));
			components.addSchemas("ValidationProblem", problemSchema(true));
			openApi.components(components);
			openApi.security(List.of(new SecurityRequirement().addList("basicAuth")));

			openApi.getPaths().forEach((path, item) -> item.readOperationsMap().forEach((method, operation) -> {
				String resource = resource(path);
				operation.setTags(List.of("me".equals(resource) ? "me" : resource));
				operation.setOperationId(operationId(method, path, resource));
				addErrors(operation, method, path, resource);
			}));
		};
	}

	private static String resource(String path) {
		if ("/api/me".equals(path)) {
			return "me";
		}
		// "/api/categories/{id}" -> ["", "api", "categories", "{id}"]
		return path.split("/")[2];
	}

	private static boolean isItemPath(String path) {
		// contains, not endsWith: /api/orders/{id}/status is still addressed by id, so it can 404
		// on an unknown order exactly as the plain item paths do.
		return path.contains("/{id}");
	}

	private static String operationId(PathItem.HttpMethod method, String path, String resource) {
		if ("me".equals(resource)) {
			return "getCurrentUser";
		}
		String singular = SINGULAR.get(resource);
		// PUT /api/orders/{id}/status moves one field rather than replacing the resource, so it
		// gets its own verb instead of being called updateOrder.
		if (path.endsWith("/status")) {
			return "change" + singular + "Status";
		}
		boolean item = isItemPath(path);
		return switch (method) {
			case GET -> item ? "get" + singular : "list" + capitalize(resource);
			case POST -> "create" + singular;
			case PUT -> "update" + singular;
			case DELETE -> "delete" + singular;
			default -> method.name().toLowerCase() + singular;
		};
	}

	private static String capitalize(String value) {
		return Character.toUpperCase(value.charAt(0)) + value.substring(1);
	}

	private static void addErrors(io.swagger.v3.oas.models.Operation operation, PathItem.HttpMethod method,
			String path, String resource) {
		boolean write = (method == PathItem.HttpMethod.POST || method == PathItem.HttpMethod.PUT);
		boolean me = "me".equals(resource);

		// 401 carries a WWW-Authenticate challenge; both 401 and 403 have an empty body.
		operation.getResponses().addApiResponse("401", new ApiResponse().description(
				"Missing or invalid credentials. Carries a `WWW-Authenticate: Basic` challenge and an empty body."));
		if (!me) {
			operation.getResponses().addApiResponse("403", new ApiResponse()
				.description("Authenticated, but the caller's roles do not grant the required permission. Empty body."));
		}
		if (write) {
			operation.getResponses().addApiResponse("400", new ApiResponse().description(
					"Bean Validation failure. The body adds an `errors` object keyed by field name.")
				.content(new Content().addMediaType(PROBLEM,
						new MediaType().schema(new Schema<>().$ref("#/components/schemas/ValidationProblem")))));
		}
		if (isItemPath(path) || (write && WRITE_CAN_404.contains(resource))) {
			String detail = isItemPath(path) ? "No row matches the id"
					: "A referenced entity does not exist, and the response names the missing id";
			operation.getResponses().addApiResponse("404", new ApiResponse().description(detail + ".")
				.content(new Content().addMediaType(PROBLEM,
						new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")))));
		}
		if (!me && (write || (method == PathItem.HttpMethod.DELETE && DELETE_CAN_CONFLICT.contains(resource)))) {
			String detail = (method == PathItem.HttpMethod.DELETE)
					? "A foreign key is still held: something references this row."
					: "The unique field is already taken by another row.";
			operation.getResponses().addApiResponse("409", new ApiResponse().description(detail)
				.content(new Content().addMediaType(PROBLEM,
						new MediaType().schema(new Schema<>().$ref("#/components/schemas/ProblemDetail")))));
		}
	}

	private static Schema<?> problemSchema(boolean withFieldErrors) {
		Schema<?> schema = new ObjectSchema().description("An RFC 9457 problem document.")
			.addProperty("type", new StringSchema().description("A URI identifying the problem type."))
			.addProperty("title", new StringSchema().example("Bad Request"))
			.addProperty("status", new IntegerSchema().example(400))
			.addProperty("detail", new StringSchema())
			.addProperty("instance", new StringSchema().description("The request path."));
		if (withFieldErrors) {
			schema.addProperty("errors", new ObjectSchema().description("Field name to message. Present on 400 only.")
				.additionalProperties(new StringSchema()));
		}
		return schema;
	}

}
```

## Known limitation: nothing detects drift

This file is a snapshot. If a controller, a request record, a response record or a `SecurityConfig`
rule changes, `openapi.yaml` silently goes stale — there is no test or build step comparing the two,
because the generator is deliberately not part of the build. Re-run the four steps above after any
change to the API surface, and re-check the error matrix against the services, since that is the part
most likely to have moved.
