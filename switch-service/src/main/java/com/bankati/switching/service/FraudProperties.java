package com.bankati.switching.service;

import java.math.BigDecimal;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bankati.fraud")
public record FraudProperties(int maxRequestsPerMinute, BigDecimal maxAmount, Duration countryWindow) {
}
