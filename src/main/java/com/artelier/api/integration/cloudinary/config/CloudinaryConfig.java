package com.artelier.api.integration.cloudinary.config;

import com.artelier.api.shared.config.properties.CloudinaryProperties;
import com.cloudinary.Cloudinary;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

/**
 * Registers the {@link Cloudinary} SDK client and the application-wide
 * {@link ObjectMapper}.
 *
 * <p>Cloudinary credentials are sourced from {@link CloudinaryProperties}.</p>
 */
@Configuration
@RequiredArgsConstructor
public class CloudinaryConfig {

    private static final String CLOUD_NAME = "cloud_name";
    private static final String API_KEY = "api_key";
    private static final String API_SECRET = "api_secret";

    private final CloudinaryProperties cloudinary;

    /**
     * Builds the Cloudinary client bean configured with the application
     * credentials.
     *
     * @return the configured {@link Cloudinary} client
     */
    @Bean
    public Cloudinary cloudinary() {
        return new Cloudinary(
                Map.of(
                        CLOUD_NAME, cloudinary.getCloudName(),
                        API_KEY, cloudinary.getApiKey(),
                        API_SECRET, cloudinary.getApiSecret()
                )
        );
    }

    /**
     * Provides the application-wide {@link ObjectMapper} bean.
     *
     * @return a fresh {@link ObjectMapper}
     */
    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper();
    }
}