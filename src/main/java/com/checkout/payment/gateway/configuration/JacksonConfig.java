package com.checkout.payment.gateway.configuration;

import com.fasterxml.jackson.databind.cfg.CoercionAction;
import com.fasterxml.jackson.databind.cfg.CoercionInputShape;
import com.fasterxml.jackson.databind.type.LogicalType;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class JacksonConfig {

  /**
   * Reject (never silently coerce) a JSON number or boolean supplied where a string is
   * expected. Coercing {@code "card_number": 4111...} into a String would drop leading
   * zeros, so a numeric card number must be a hard deserialization failure.
   */
  @Bean
  Jackson2ObjectMapperBuilderCustomizer rejectScalarCoercionToString() {
    return builder -> builder.postConfigurer(mapper -> mapper
        .coercionConfigFor(LogicalType.Textual)
        .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
        .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
        .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail));
  }
}