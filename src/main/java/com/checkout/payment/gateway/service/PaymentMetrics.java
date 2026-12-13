package com.checkout.payment.gateway.service;

import com.checkout.payment.gateway.model.Outcome;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/**
 * One place that owns the application's metrics, so names and tags stay consistent.
 *
 * <ul>
 *   <li>{@code payments.outcome} — a counter tagged by {@link Outcome}, one increment per
 *       terminal outcome (mirrors the per-outcome log line).</li>
 *   <li>{@code bank.request.duration} — a timer tagged by bank HTTP status.</li>
 * </ul>
 */
@Component
public class PaymentMetrics {

  private final MeterRegistry registry;

  public PaymentMetrics(MeterRegistry registry) {
    this.registry = registry;
  }

  public void recordOutcome(Outcome outcome) {
    registry.counter("payments.outcome", "outcome", outcome.name()).increment();
  }

  public void recordBankCall(String bankStatus, long latencyMs) {
    registry.timer("bank.request.duration", "status", bankStatus)
        .record(latencyMs, TimeUnit.MILLISECONDS);
  }
}