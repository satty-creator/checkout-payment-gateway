package com.checkout.payment.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.checkout.payment.gateway.client.AcquiringBank;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import com.checkout.payment.gateway.repository.PaymentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PaymentServiceTest {

  private final AcquiringBank acquiringBank = mock(AcquiringBank.class);
  private final PaymentRepository repository = mock(PaymentRepository.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-02-01T10:00:00Z"), ZoneOffset.UTC);
  private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();
  private final PaymentService service =
      new PaymentService(repository, acquiringBank, clock, new PaymentMetrics(meterRegistry));

  private static final CardDetails CARD = new CardDetails("4111111111111111", 4, 2027, "123");

  @Test
  void authorizedResultIsStoredAsAuthorizedWithAuthCode() {
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenReturn(new BankAuthorization(true, "auth-1"));

    Payment payment = service.process(CARD, 1050L, "GBP");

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

    Payment payment = service.process(CARD, 1050L, "GBP");

    assertThat(payment.status()).isEqualTo(PaymentStatus.DECLINED);
    verify(repository).save(payment);
  }

  @Test
  void bankFailureSavesNothingAndPropagates() {
    when(acquiringBank.authorize(CARD, 1050L, "GBP"))
        .thenThrow(new BankTimeoutException("timeout"));

    assertThatThrownBy(() -> service.process(CARD, 1050L, "GBP"))
        .isInstanceOf(BankTimeoutException.class);
    verify(repository, never()).save(any());
  }
}