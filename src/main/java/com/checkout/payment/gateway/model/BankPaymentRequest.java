package com.checkout.payment.gateway.model;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Wire contract for the acquiring-bank simulator. Field names are pinned with
 * {@code @JsonProperty} so the external contract is independent of the gateway's
 * global snake_case setting.
 */
public record BankPaymentRequest(
    @JsonProperty("card_number") String cardNumber,
    @JsonProperty("expiry_date") String expiryDate,
    @JsonProperty("currency") String currency,
    @JsonProperty("amount") long amount,
    @JsonProperty("cvv") String cvv) {
}