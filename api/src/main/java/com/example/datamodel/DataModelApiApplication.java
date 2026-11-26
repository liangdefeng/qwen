package com.example.datamodel;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class DataModelApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(DataModelApiApplication.class, args);
	}

}
