package com.checkout.payment.gateway.exception;

/** The gateway sent the bank a request it rejected, or an unreadable response. */
public class BankErrorException extends RuntimeException {

  public BankErrorException(String message, Throwable cause) {
    super(message, cause);
  }

  public BankErrorException(String message) {
    super(message);
  }
}