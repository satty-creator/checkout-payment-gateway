package com.checkout.payment.gateway.model;

public record CardDetails(String pan, int expiryMonth, int expiryYear, String cvv) {

  public String lastFour() {
    return pan.substring(pan.length() - 4);
  }

  @Override
  public String toString() {
    return "CardDetails{lastFour=" + lastFour()
        + ", expiryMonth=" + expiryMonth
        + ", expiryYear=" + expiryYear + "}";
  }
}