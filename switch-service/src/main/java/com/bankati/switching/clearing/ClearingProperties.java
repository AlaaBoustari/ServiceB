package com.bankati.switching.clearing;

import java.time.LocalTime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bankati.clearing")
public record ClearingProperties(LocalTime closingTime, String acquirerCode) {
}
