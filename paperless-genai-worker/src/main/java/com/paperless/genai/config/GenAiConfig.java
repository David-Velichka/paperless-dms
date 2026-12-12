package com.paperless.genai.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(GenAiProperties.class)
public class GenAiConfig {

    // Own client instead of the auto-configured one: the key is validated by GenAiProperties and the call gets a timeout.
    // The SDK retry is switched off (one attempt), so the retry is done in one place only.
    @Bean
    public Client geminiClient(GenAiProperties properties) {
        HttpOptions httpOptions = HttpOptions.builder()
                .timeout((int) properties.timeout().toMillis())
                .retryOptions(HttpRetryOptions.builder().attempts(1).build())
                .build();
        return Client.builder()
                .apiKey(properties.apiKey())
                .httpOptions(httpOptions)
                .build();
    }
}
