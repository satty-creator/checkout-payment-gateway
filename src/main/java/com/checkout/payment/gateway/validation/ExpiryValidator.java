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
    // Bound the year before building a YearMonth. YearMonth.of rejects years outside
    // +/-999,999,999 with a DateTimeException; left unguarded that escapes the validator
    // as a 500 instead of a clean 400. An out-of-range year is invalid anyway.
    boolean valid;
    if (year < now.getYear() || year > now.getYear() + MAX_YEARS_AHEAD) {
      valid = false;
    } else {
      valid = !YearMonth.of(year, month).isBefore(now);
    }

    if (!valid) {
      context.disableDefaultConstraintViolation();
      context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
          .addPropertyNode("expiryMonth")
          .addConstraintViolation();
    }
    return valid;
  }
}