package com.checkout.payment.gateway.exception;

/** The bank definitively did not process the payment (no money moved). */
public class BankUnavailableException extends RuntimeException {

  public BankUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }

  public BankUnavailableException(String message) {
    super(message);
  }
}