package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.client.AcquiringBank;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.model.Outcome;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import com.checkout.payment.gateway.repository.PaymentRepository;
import java.time.Clock;
import java.time.Instant;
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

  public PaymentService(PaymentRepository paymentRepository, AcquiringBank acquiringBank,
      Clock clock, PaymentMetrics metrics) {
    this.paymentRepository = paymentRepository;
    this.acquiringBank = acquiringBank;
    this.clock = clock;
    this.metrics = metrics;
  }

  public Payment getPayment(UUID id) {
    return paymentRepository.findById(id)
        .orElseThrow(() -> new PaymentNotFoundException(id));
  }

  public Payment process(CardDetails card, long amount, String currency) {
    // A bank exception propagates here: nothing is persisted when the outcome
    // is a failure or unknown, so a retry can be a fresh attempt.
    BankAuthorization authorization = acquiringBank.authorize(card, amount, currency);

    PaymentStatus status =
        authorization.authorized() ? PaymentStatus.AUTHORIZED : PaymentStatus.DECLINED;
    Payment payment = new Payment(
        UUID.randomUUID(),
        status,
        card.lastFour(),
        card.expiryMonth(),
        card.expiryYear(),
        currency,
        amount,
        authorization.authorizationCode(),
        Instant.now(clock));

    paymentRepository.save(payment);

    // Terminal outcome: one metric increment and one log line, using the shared Outcome
    // vocabulary. requestId is carried by the MDC (see the logging pattern), not repeated
    // here. Only non-sensitive identifiers are logged — never PAN/CVV/expiry/amount.
    Outcome outcome = status == PaymentStatus.AUTHORIZED ? Outcome.AUTHORIZED : Outcome.DECLINED;
    metrics.recordOutcome(outcome);
    LOG.info("payment outcome={} paymentId={}", outcome, payment.id());
    return payment;
  }
}