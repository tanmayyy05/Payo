package com.payo;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class PayoBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(PayoBackendApplication.class, args);
        System.out.println("Payo Backend Application started successfully.");
    }
}
