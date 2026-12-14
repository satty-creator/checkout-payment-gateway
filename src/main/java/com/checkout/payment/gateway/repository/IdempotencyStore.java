package com.checkout.payment.gateway.repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Remembers which payment a client's {@code Idempotency-Key} already produced, so a retried
 * request returns the original payment instead of charging the card a second time.
 */
public interface IdempotencyStore {

  /**
   * Atomically claim a key for a new payment. Returns empty if the claim was granted (this
   * caller is the first to use the key and now owns it); otherwise returns the id already held
   * against the key, so the caller can return that original payment instead of calling the bank.
   */
  Optional<UUID> reserve(String idempotencyKey, UUID paymentId);

  /** Drop a previously reserved key so a failed attempt can be retried as a fresh payment. */
  void release(String idempotencyKey);
}
