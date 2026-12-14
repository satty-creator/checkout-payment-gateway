package com.checkout.payment.gateway.model;

import java.time.Instant;
import java.util.UUID;

public record Payment(
    UUID id,
    PaymentStatus status,
    String lastFour,
    int expiryMonth,
    int expiryYear,
    String currency,
    long amount,
    String authorizationCode,
    Instant createdAt) {

  public Payment {
    if (status == PaymentStatus.REJECTED) {
      throw new IllegalArgumentException("A stored payment cannot have status REJECTED");
    }
  }
}