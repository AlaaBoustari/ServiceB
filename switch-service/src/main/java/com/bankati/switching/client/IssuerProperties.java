package com.bankati.switching.client;

import java.time.Duration;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bankati.issuers")
public record IssuerProperties(Map<String, String> urls, Duration connectTimeout, Duration readTimeout) {
}
