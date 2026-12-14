package com.checkout.payment.gateway.exception;

/** A payment with the same {@code Idempotency-Key} is already being processed. */
public class PaymentInProgressException extends RuntimeException {

  public PaymentInProgressException(String message) {
    super(message);
  }
}
