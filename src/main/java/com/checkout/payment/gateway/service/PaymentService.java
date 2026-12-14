package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.AcquiringBank;
import com.checkout.payment.gateway.exception.PaymentInProgressException;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.model.Outcome;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import com.checkout.payment.gateway.repository.IdempotencyStore;
import com.checkout.payment.gateway.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class PaymentService {

  private static final Logger LOG = LoggerFactory.getLogger(PaymentService.class);

  private final PaymentRepository paymentRepository;
  private final AcquiringBank acquiringBank;
  private final Clock clock;
  private final PaymentMetrics metrics;
  private final IdempotencyStore idempotencyStore;

  public PaymentService(PaymentRepository paymentRepository, AcquiringBank acquiringBank,
      Clock clock, PaymentMetrics metrics, IdempotencyStore idempotencyStore) {
    this.paymentRepository = paymentRepository;
    this.acquiringBank = acquiringBank;
    this.clock = clock;
    this.metrics = metrics;
    this.idempotencyStore = idempotencyStore;
  }

  public Payment getPayment(UUID id) {
    return paymentRepository.findById(id)
        .orElseThrow(() -> new PaymentNotFoundException(id));
  }

  public Payment process(CardDetails card, long amount, String currency, String idempotencyKey) {
    String key = normalizeKey(idempotencyKey);
    UUID paymentId = UUID.randomUUID();

    // Atomically claim the key before calling the bank. If the key is already taken we never
    // call the bank again, so a retried request cannot charge the card a second time.
    if (key != null) {
      Optional<UUID> existing = idempotencyStore.reserve(key, paymentId);
      if (existing.isPresent()) {
        return replayOrConflict(existing.get());
      }
    }

    try {
      return authorizeAndStore(card, amount, currency, paymentId);
    } catch (RuntimeException ex) {
      // The attempt failed and nothing was persisted: drop the claim so a retry with the same
      // key is a fresh attempt rather than a replay of a payment that never happened.
      if (key != null) {
        idempotencyStore.release(key);
      }
      throw ex;
    }
  }

  private Payment replayOrConflict(UUID existingId) {
    Optional<Payment> original = paymentRepository.findById(existingId);
    if (original.isPresent()) {
      LOG.info("payment idempotent=replay paymentId={}", existingId);
      return original.get();
    }
    // The key is claimed but no payment is stored yet: the first request is still in flight.
    LOG.warn("payment idempotent=conflict reason=in_progress");
    throw new PaymentInProgressException(
        "A payment with this Idempotency-Key is already being processed");
  }

  private Payment authorizeAndStore(CardDetails card, long amount, String currency,
      UUID paymentId) {
    // A bank exception propagates out of here: nothing is persisted when the outcome
    // is a failure or unknown, so a retry can be a fresh attempt.
    BankAuthorization authorization = acquiringBank.authorize(card, amount, currency);

    PaymentStatus status =
        authorization.authorized() ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED;
    Payment payment = new Payment(
        paymentId,
        status,
        card.lastFour(),
        card.expiryMonth(),
        card.expiryYear(),
        currency,
        amount,
        authorization.authorizationCode(),
        Instant.now(clock));

    paymentRepository.save(payment);

    Outcome outcome = status == PaymentStatus.AUTHORIZED ? Outcome.AUTHORIZED : Outcome.DECLINED;
    metrics.recordOutcome(outcome);
    LOG.info("payment outcome={} paymentId={}", outcome, payment.id());
    return payment;
  }

  private static String normalizeKey(String idempotencyKey) {
    return (idempotencyKey == null || idempotencyKey.isBlank()) ? null : idempotencyKey;
  }
}