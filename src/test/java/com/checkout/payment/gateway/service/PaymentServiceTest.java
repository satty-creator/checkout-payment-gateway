package com.checkout.payment.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.client.AcquiringBank;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.exception.PaymentInProgressException;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import com.checkout.payment.gateway.repository.InMemoryIdempotencyStore;
import com.checkout.payment.gateway.repository.InMemoryPaymentRepository;
import com.checkout.payment.gateway.repository.PaymentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class PaymentServiceTest {

  private final AcquiringBank acquiringBank = mock(AcquiringBank.class);
  private final PaymentRepository repository = mock(PaymentRepository.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-02-01T10:00:00Z"), ZoneOffset.UTC);
  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final PaymentService service = new PaymentService(
      repository, acquiringBank, clock, new PaymentMetrics(meterRegistry),
      new InMemoryIdempotencyStore());

  private static final CardDetails CARD = new CardDetails("4111111111111111", 4, 2027, "123");

  @Test
  void authorizedResultIsStoredAsAuthorizedWithAuthCode() {
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenReturn(new BankAuthorization(true, "auth-1"));

    Payment payment = service.process(CARD, 1050L, "GBP", null);

    assertThat(payment.status()).isEqualTo(PaymentStatus.AUTHORIZED);
    assertThat(payment.authorizationCode()).isEqualTo("auth-1");
    assertThat(payment.lastFour()).isEqualTo("1111");
    assertThat(payment.amount()).isEqualTo(1050L);
    assertThat(payment.createdAt()).isEqualTo(Instant.parse("2026-02-01T10:00:00Z"));
    verify(repository).save(payment);
    assertThat(meterRegistry.counter("payments.outcome", "outcome", "AUTHORIZED").count())
        .isEqualTo(1.0);
  }

  @Test
  void unauthorizedResultIsStoredAsDeclined() {
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenReturn(new BankAuthorization(false, null));

    Payment payment = service.process(CARD, 1050L, "GBP", null);

    assertThat(payment.status()).isEqualTo(PaymentStatus.DECLINED);
    verify(repository).save(payment);
  }

  @Test
  void bankFailureSavesNothingAndPropagates() {
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenThrow(new BankTimeoutException("timeout"));

    assertThatThrownBy(() -> service.process(CARD, 1050L, "GBP", null))
        .isInstanceOf(BankTimeoutException.class);
    verify(repository, never()).save(any());
  }

  @Test
  void sameIdempotencyKeyReplaysStoredPaymentWithoutCallingBankAgain() {
    // Real in-memory stores so the replay lookup actually finds the saved payment.
    PaymentService svc = new PaymentService(
        new InMemoryPaymentRepository(), acquiringBank, clock,
        new PaymentMetrics(new SimpleMeterRegistry()), new InMemoryIdempotencyStore());
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenReturn(new BankAuthorization(true, "auth-1"));

    Payment first = svc.process(CARD, 1050L, "GBP", "key-123");
    Payment second = svc.process(CARD, 1050L, "GBP", "key-123");

    assertThat(second.id()).isEqualTo(first.id());
    verify(acquiringBank, times(1)).authorize(CARD, 1050L, "GBP");
  }

  @Test
  void bankFailureReleasesKeySoARetryWithSameKeyCallsBankAgain() {
    PaymentService svc = new PaymentService(
        new InMemoryPaymentRepository(), acquiringBank, clock,
        new PaymentMetrics(new SimpleMeterRegistry()), new InMemoryIdempotencyStore());
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenThrow(new BankTimeoutException("timeout"))
        .thenReturn(new BankAuthorization(true, "auth-1"));

    assertThatThrownBy(() -> svc.process(CARD, 1050L, "GBP", "key-retry"))
        .isInstanceOf(BankTimeoutException.class);
    Payment retry = svc.process(CARD, 1050L, "GBP", "key-retry");

    assertThat(retry.status()).isEqualTo(PaymentStatus.AUTHORIZED);
    verify(acquiringBank, times(2)).authorize(CARD, 1050L, "GBP");
  }

  @Test
  void concurrentDuplicateWhileWinnerInFlightReturnsConflict() throws Exception {
    PaymentService svc = new PaymentService(
        new InMemoryPaymentRepository(), acquiringBank, clock,
        new PaymentMetrics(new SimpleMeterRegistry()), new InMemoryIdempotencyStore());

    // The winning thread blocks inside the bank call (key claimed, payment not yet saved)
    // until we release it, so the duplicate request races it for real rather than a pre-seed.
    CountDownLatch bankEntered = new CountDownLatch(1);
    CountDownLatch releaseBank = new CountDownLatch(1);
    when(acquiringBank.authorize(CARD, 1050L, "GBP")).thenAnswer(invocation -> {
      bankEntered.countDown();
      releaseBank.await(2, TimeUnit.SECONDS);
      return new BankAuthorization(true, "auth-1");
    });

    ExecutorService pool = Executors.newSingleThreadExecutor();
    Future<Payment> winner = pool.submit(() -> svc.process(CARD, 1050L, "GBP", "race-key"));
    try {
      assertThat(bankEntered.await(2, TimeUnit.SECONDS)).isTrue();

      // Same key, while the winner is still in flight: must not reach the bank.
      assertThatThrownBy(() -> svc.process(CARD, 1050L, "GBP", "race-key"))
          .isInstanceOf(PaymentInProgressException.class);

      releaseBank.countDown();
      assertThat(winner.get(2, TimeUnit.SECONDS).status()).isEqualTo(PaymentStatus.AUTHORIZED);
      verify(acquiringBank, times(1)).authorize(CARD, 1050L, "GBP");
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void differentIdempotencyKeysAreProcessedIndependently() {
    PaymentService svc = new PaymentService(
        new InMemoryPaymentRepository(), acquiringBank, clock,
        new PaymentMetrics(new SimpleMeterRegistry()), new InMemoryIdempotencyStore());
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenReturn(new BankAuthorization(true, "auth-1"));

    Payment first = svc.process(CARD, 1050L, "GBP", "key-a");
    Payment second = svc.process(CARD, 1050L, "GBP", "key-b");

    assertThat(second.id()).isNotEqualTo(first.id());
    verify(acquiringBank, times(2)).authorize(CARD, 1050L, "GBP");
  }
}