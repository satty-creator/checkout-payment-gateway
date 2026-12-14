package com.checkout.payment.gateway.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import com.checkout.payment.gateway.configuration.PaymentProperties;
import com.checkout.payment.gateway.model.PaymentRequest;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder;
import jakarta.validation.ConstraintValidatorContext.ConstraintViolationBuilder.NodeBuilderCustomizableContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PaymentRequestValidationTest {

  private final Clock clock = Clock.fixed(Instant.parse("2026-01-15T00:00:00Z"), ZoneOffset.UTC);
  private final ExpiryValidator expiryValidator = new ExpiryValidator(clock);
  private final SupportedCurrencyValidator currencyValidator =
      new SupportedCurrencyValidator(new PaymentProperties(Set.of("GBP", "USD", "EUR")));

  private static PaymentRequest withExpiry(int month, int year) {
    return new PaymentRequest("4111111111111111", month, year, "GBP", 1050L, "123");
  }

  private static ConstraintValidatorContext mockContext() {
    ConstraintValidatorContext ctx = mock(ConstraintValidatorContext.class);
    ConstraintViolationBuilder builder = mock(ConstraintViolationBuilder.class);
    NodeBuilderCustomizableContext node = mock(NodeBuilderCustomizableContext.class);
    lenient().when(ctx.getDefaultConstraintMessageTemplate()).thenReturn("invalid");
    lenient().when(ctx.buildConstraintViolationWithTemplate(any())).thenReturn(builder);
    lenient().when(builder.addPropertyNode(any())).thenReturn(node);
    return ctx;
  }

  @Test
  void expiryInCurrentMonthIsValid() {
    assertThat(expiryValidator.isValid(withExpiry(1, 2026), mockContext())).isTrue();
  }

  @Test
  void expiryLastMonthIsInvalid() {
    assertThat(expiryValidator.isValid(withExpiry(12, 2025), mockContext())).isFalse();
  }

  @Test
  void expiryAtTwentyYearHorizonIsValid() {
    assertThat(expiryValidator.isValid(withExpiry(1, 2046), mockContext())).isTrue();
  }

  @Test
  void expiryBeyondTwentyYearHorizonIsInvalid() {
    assertThat(expiryValidator.isValid(withExpiry(1, 2047), mockContext())).isFalse();
  }

  @Test
  void absurdlyLargeExpiryYearIsInvalidNotAnException() {
    // A year beyond YearMonth's range must fail validation cleanly, not throw (which would
    // surface as a 500 instead of a 400).
    assertThat(expiryValidator.isValid(withExpiry(1, Integer.MAX_VALUE), mockContext())).isFalse();
  }

  @Test
  void nullExpiryFieldsDeferToNotNull() {
    assertThat(expiryValidator.isValid(
        new PaymentRequest("4111111111111111", null, null, "GBP", 1050L, "123"), mockContext()))
        .isTrue();
  }

  @Test
  void supportedCurrencyIsValid() {
    assertThat(currencyValidator.isValid("GBP", mockContext())).isTrue();
  }

  @Test
  void lowercaseCurrencyIsInvalid() {
    assertThat(currencyValidator.isValid("gbp", mockContext())).isFalse();
  }

  @Test
  void unsupportedCurrencyIsInvalid() {
    assertThat(currencyValidator.isValid("JPY", mockContext())).isFalse();
  }

  @Test
  void nullCurrencyDefersToNotBlank() {
    assertThat(currencyValidator.isValid(null, mockContext())).isTrue();
  }

  @Test
  void toStringRevealsNeitherPanNorCvv() {
    PaymentRequest request = new PaymentRequest("4111111111111111", 12, 2027, "GBP", 1050L, "999");

    assertThat(request.toString())
        .doesNotContain("4111111111111111")
        .doesNotContain("999");
  }
}