package com.example.datamodel.ui.api;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Boot 4.1.2 does not auto-configure a {@code RestClient.Builder} from the webmvc starter alone, so
 * one is declared here.
 *
 * <p>{@link ApiClient} takes the builder rather than calling {@code RestClient.builder()} itself
 * specifically so a test can bind a mock HTTP server to it and assert what actually goes over the
 * wire — credentials, query parameters, request bodies and the paged envelope.
 */
@Configuration
public class UiClientConfig {

	@Bean
	public RestClient.Builder restClientBuilder() {
		return RestClient.builder();
	}

}
