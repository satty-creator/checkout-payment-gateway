package com.checkout.payment.gateway.repository;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Repository;

/**
 * Thread-safe, in-memory {@link IdempotencyStore}. Like {@link InMemoryPaymentRepository} it is
 * not durable: keys are lost on restart. The claim uses {@link ConcurrentHashMap#putIfAbsent},
 * which is atomic, so two concurrent requests with the same key can never both win it. A
 * production store would live in the same datastore as the payments and use a unique constraint
 * to get the same guarantee across many application instances.
 */
@Repository
public class InMemoryIdempotencyStore implements IdempotencyStore {

  private final ConcurrentHashMap<String, UUID> keyToPaymentId = new ConcurrentHashMap<>();

  @Override
  public Optional<UUID> reserve(String idempotencyKey, UUID paymentId) {
    return Optional.ofNullable(keyToPaymentId.putIfAbsent(idempotencyKey, paymentId));
  }

  @Override
  public void release(String idempotencyKey) {
    keyToPaymentId.remove(idempotencyKey);
  }
}
