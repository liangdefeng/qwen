package com.example.datamodel.ui;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * The Vaadin Flow console, deployed as its own application.
 *
 * <p>It has no database and no JPA: everything it knows about the models comes from HTTP calls to
 * the {@code api} application. The two are separately deployable and share no code — this module
 * deliberately does not depend on the api jar, so the API's entities and persistence layer never
 * reach the console's classpath.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class UiApplication {

	public static void main(String[] args) {
		SpringApplication.run(UiApplication.class, args);
	}

}
