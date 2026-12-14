package de.example.mustanggateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class MustangGatewayApplication {
    public static void main(String[] args) {
        SpringApplication.run(MustangGatewayApplication.class, args);
    }
}
