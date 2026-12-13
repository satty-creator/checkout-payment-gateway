package com.checkout.payment.gateway.configuration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class PropertiesBindingTest {

  @Autowired
  private BankProperties bankProperties;

  @Autowired
  private PaymentProperties paymentProperties;

  @Test
  void bankPropertiesBindFromConfiguration() {
    assertThat(bankProperties.baseUrl()).isEqualTo("http://localhost:8080");
    assertThat(bankProperties.readTimeout()).isEqualTo(Duration.ofSeconds(5));
  }

  @Test
  void paymentPropertiesBindSupportedCurrencies() {
    assertThat(paymentProperties.supportedCurrencies()).contains("GBP", "USD", "EUR");
  }
}