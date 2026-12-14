package com.checkout.payment.gateway.model;

/**
 * The single, shared vocabulary of terminal payment outcomes. Every log line and every
 * metric uses these names so logs and dashboards line up across the whole application.
 */
public enum Outcome {
  AUTHORIZED,
  DECLINED,
  REJECTED,
  BANK_UNAVAILABLE,
  UNKNOWN,
  BANK_ERROR,
  ERROR
}