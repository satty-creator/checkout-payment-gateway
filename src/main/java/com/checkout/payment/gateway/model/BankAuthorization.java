package com.checkout.payment.gateway.model;

public record BankAuthorization(boolean authorized, String authorizationCode) {
}