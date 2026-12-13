package com.checkout.payment.gateway.configuration;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bank")
public record BankProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {
}