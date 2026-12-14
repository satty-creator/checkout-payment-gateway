package com.checkout.payment.gateway.exception;

import com.checkout.payment.gateway.model.Outcome;
import com.checkout.payment.gateway.service.PaymentMetrics;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

  private final PaymentMetrics metrics;

  public GlobalExceptionHandler(PaymentMetrics metrics) {
    this.metrics = metrics;
  }

  @ExceptionHandler(PaymentNotFoundException.class)
  public ProblemDetail handleNotFound(PaymentNotFoundException ex) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
  }

  @ExceptionHandler(PaymentInProgressException.class)
  public ProblemDetail handlePaymentInProgress(PaymentInProgressException ex) {
    return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
  }

  @ExceptionHandler(BankUnavailableException.class)
  public ProblemDetail handleBankUnavailable(BankUnavailableException ex) {
    record(Outcome.BANK_UNAVAILABLE);
    LOG.warn("payment outcome={} reason={}", Outcome.BANK_UNAVAILABLE, ex.getMessage());
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_GATEWAY, "The payment could not be processed by the bank");
  }

  @ExceptionHandler(BankTimeoutException.class)
  public ProblemDetail handleBankTimeout(BankTimeoutException ex) {
    record(Outcome.UNKNOWN);
    LOG.warn("payment outcome={} reason={}", Outcome.UNKNOWN, ex.getMessage());
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.GATEWAY_TIMEOUT, "The payment outcome at the bank is unknown");
  }

  @ExceptionHandler(BankErrorException.class)
  public ProblemDetail handleBankError(BankErrorException ex) {
    record(Outcome.BANK_ERROR);
    LOG.error("payment outcome={} reason={}", Outcome.BANK_ERROR, ex.getMessage());
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.INTERNAL_SERVER_ERROR, "The payment could not be processed");
  }

  @ExceptionHandler(Exception.class)
  public ProblemDetail handleUnexpected(Exception ex) {
    record(Outcome.ERROR);
    LOG.error("payment outcome={}", Outcome.ERROR, ex);
    return ProblemDetail.forStatusAndDetail(
        HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
  }

  @Override
  protected ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status,
      WebRequest request) {
    List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
        .map(fe -> Map.of(
            "field", snakeCase(fe.getField()),
            "code", errorCode(fe),
            "message", safeMessage(fe)))
        .distinct()
        .toList();

    record(Outcome.REJECTED);
    LOG.info("payment outcome={} errorCount={}", Outcome.REJECTED, errors.size());
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST, "The payment was rejected because the request failed validation");
    problem.setProperty("payment_status", "Rejected");
    problem.setProperty("errors", errors);
    return ResponseEntity.badRequest().body(problem);
  }

  @Override
  protected ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex, HttpHeaders headers, HttpStatusCode status,
      WebRequest request) {
    // Never surface ex.getMessage(): it can echo the raw request body (e.g. the PAN).
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(
        HttpStatus.BAD_REQUEST, "The payment was rejected because the request body was invalid");
    problem.setProperty("payment_status", "Rejected");
    return ResponseEntity.badRequest().body(problem);
  }

  private void record(Outcome outcome) {
    metrics.recordOutcome(outcome);
  }

  private static String errorCode(FieldError fieldError) {
    String[] codes = fieldError.getCodes();
    String constraint = (codes != null && codes.length > 0) ? codes[codes.length - 1] : "";
    String field = snakeCase(fieldError.getField());
    return switch (constraint) {
      case "NotNull", "NotBlank" -> field + "_required";
      case "ValidExpiry" -> "expiry_invalid";
      case "SupportedCurrency" -> "currency_unsupported";
      default -> field + "_invalid";
    };
  }

  private static String safeMessage(FieldError fieldError) {
    String message = fieldError.getDefaultMessage();
    return message == null ? "Invalid value" : message;
  }

  private static String snakeCase(String field) {
    return ((PropertyNamingStrategies.NamingBase) PropertyNamingStrategies.SNAKE_CASE)
        .translate(field);
  }
}