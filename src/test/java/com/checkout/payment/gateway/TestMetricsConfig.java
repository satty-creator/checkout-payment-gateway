package com.checkout.payment.gateway;

import com.checkout.payment.gateway.service.PaymentMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Supplies a real (in-memory) {@link MeterRegistry} and {@link PaymentMetrics} to
 * {@code @WebMvcTest} slices, which do not auto-configure metrics. Import it wherever the
 * controller advice (which depends on {@link PaymentMetrics}) is loaded.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestMetricsConfig {

  @Bean
  MeterRegistry meterRegistry() {
    return new SimpleMeterRegistry();
  }

  @Bean
  PaymentMetrics paymentMetrics(MeterRegistry meterRegistry) {
    return new PaymentMetrics(meterRegistry);
  }
}