package com.checkout.payment.gateway.validation;

import com.checkout.payment.gateway.model.PaymentRequest;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import java.time.Clock;
import java.time.YearMonth;
import org.springframework.stereotype.Component;

@Component
public class ExpiryValidator implements ConstraintValidator<ValidExpiry, PaymentRequest> {

  private static final int MAX_YEARS_AHEAD = 20;

  private final Clock clock;

  public ExpiryValidator(Clock clock) {
    this.clock = clock;
  }

  @Override
  public boolean isValid(PaymentRequest request, ConstraintValidatorContext context) {
    Integer month = request.expiryMonth();
    Integer year = request.expiryYear();
    if (month == null || year == null || month < 1 || month > 12) {
      return true; // defer to @NotNull / @Min / @Max; no double error
    }

    YearMonth now = YearMonth.now(clock);
    YearMonth expiry = YearMonth.of(year, month);
    boolean valid = !expiry.isBefore(now) && year <= now.getYear() + MAX_YEARS_AHEAD;

    if (!valid) {
      context.disableDefaultConstraintViolation();
      context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
          .addPropertyNode("expiryMonth")
          .addConstraintViolation();
    }
    return valid;
  }
}