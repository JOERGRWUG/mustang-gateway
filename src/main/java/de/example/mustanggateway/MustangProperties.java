package de.example.mustanggateway;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "mustang")
public record MustangProperties(String jarPath, String javaCmd, String xmx,
                                int timeoutSeconds, int maxConcurrent, String apiKey) {
}
