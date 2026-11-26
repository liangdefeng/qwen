package com.example.datamodel.ui.dto;

import java.util.List;

/**
 * The console's own copy of the API's wire format.
 *
 * <p>Duplicated from the api module on purpose. The alternative — depending on the api jar — would
 * put Hibernate, the JPA entities and the whole persistence layer on the console's classpath, which
 * is precisely what running as a separate application is meant to avoid. The cost is that these
 * records must be kept in step with the API by hand; a change to the API's JSON that is not mirrored
 * here shows up as a deserialization failure, which {@code ApiClientTest} is where to look first.
 */
public record CategoryResponse(Long id, String name, String description) {

}
