package com.checkout.payment.gateway.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.checkout.payment.gateway.client.AcquiringBank;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.repository.InMemoryIdempotencyStore;
import com.checkout.payment.gateway.repository.InMemoryPaymentRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

class PaymentLoggingTest {

  private static final String PAN = "4111111111111111";
  private static final String CVV = "123";

  private final AcquiringBank acquiringBank = mock(AcquiringBank.class);
  private final Clock clock = Clock.fixed(Instant.parse("2026-02-01T10:00:00Z"), ZoneOffset.UTC);
  private final PaymentService service = new PaymentService(
      new InMemoryPaymentRepository(), acquiringBank, clock,
      new PaymentMetrics(new SimpleMeterRegistry()), new InMemoryIdempotencyStore());

  private Logger serviceLogger;
  private ListAppender<ILoggingEvent> appender;

  @BeforeEach
  void attachAppender() {
    serviceLogger = (Logger) LoggerFactory.getLogger(PaymentService.class);
    appender = new ListAppender<>();
    appender.start();
    serviceLogger.addAppender(appender);
  }

  @AfterEach
  void detachAppender() {
    serviceLogger.detachAppender(appender);
    MDC.clear();
  }

  @Test
  void logsOutcomeWithRequestIdAndNoCardSecrets() {
    MDC.put("requestId", "req-logging-test");
    when(acquiringBank.authorize(org.mockito.ArgumentMatchers.any(),
        org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString()))
        .thenReturn(new BankAuthorization(true, "auth-1"));

    service.process(new CardDetails(PAN, 4, 2027, CVV), 1050L, "GBP", null);

    String logs = appender.list.stream()
        .map(ILoggingEvent::getFormattedMessage)
        .collect(Collectors.joining("\n"));

    assertThat(logs).contains("outcome=AUTHORIZED");
    // Correlation id travels on the MDC (rendered by the logging pattern), not duplicated
    // into the message body.
    assertThat(appender.list)
        .anyMatch(e -> "req-logging-test".equals(e.getMDCPropertyMap().get("requestId")));
    // No card secrets anywhere in the log output.
    assertThat(logs).doesNotContain(PAN);
    assertThat(logs.toLowerCase()).doesNotContain("cvv");
  }
}