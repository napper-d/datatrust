package com.example.datatrust;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class DataTrustApplication {

    public static void main(String[] args) {
        SpringApplication.run(DataTrustApplication.class, args);
    }
}
