package com.checkout.payment.gateway.model;


public final class PaymentMapper {

  private PaymentMapper() {
  }

  public static PaymentResponse toResponse(Payment payment) {
    return new PaymentResponse(
        payment.id(),
        payment.status(),
        payment.lastFour(),
        payment.expiryMonth(),
        payment.expiryYear(),
        payment.currency(),
        payment.amount());
  }
}