package com.checkout.payment.gateway.validation;

import com.checkout.payment.gateway.configuration.PaymentProperties;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class SupportedCurrencyValidator implements ConstraintValidator<SupportedCurrency, String> {

  private final PaymentProperties paymentProperties;

  public SupportedCurrencyValidator(PaymentProperties paymentProperties) {
    this.paymentProperties = paymentProperties;
  }

  @Override
  public boolean isValid(String currency, ConstraintValidatorContext context) {
    if (!StringUtils.hasText(currency)) {
      return true; // defer to @NotBlank; no double error
    }
    return paymentProperties.supportedCurrencies().contains(currency);
  }
}