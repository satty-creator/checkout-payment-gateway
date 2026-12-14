package com.checkout.payment.gateway.exception;

/** The outcome at the bank is unknown (timeout, reset, or unclassified 5xx). */
public class BankTimeoutException extends RuntimeException {

  public BankTimeoutException(String message, Throwable cause) {
    super(message, cause);
  }

  public BankTimeoutException(String message) {
    super(message);
  }
}