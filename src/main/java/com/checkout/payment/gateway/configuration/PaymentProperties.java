package com.checkout.payment.gateway.configuration;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("payments")
public record PaymentProperties(Set<String> supportedCurrencies) {
}