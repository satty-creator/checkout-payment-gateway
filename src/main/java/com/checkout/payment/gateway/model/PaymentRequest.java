package com.checkout.payment.gateway.model;

import com.checkout.payment.gateway.validation.SupportedCurrency;
import com.checkout.payment.gateway.validation.ValidExpiry;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

@ValidExpiry
public record PaymentRequest(
    @NotBlank @Pattern(regexp = "\\d{14,19}") String cardNumber,
    @NotNull @Min(1) @Max(12) Integer expiryMonth,
    @NotNull Integer expiryYear,
    @NotBlank @SupportedCurrency String currency,
    @NotNull @Positive Long amount,
    @NotBlank @Pattern(regexp = "\\d{3,4}") String cvv) {

  @Override
  public String toString() {
    return "PaymentRequest{currency=" + currency
        + ", amount=" + amount
        + ", expiryMonth=" + expiryMonth
        + ", expiryYear=" + expiryYear + "}";
  }
}