package com.checkout.payment.gateway.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class InMemoryPaymentRepositoryTest {

  private final PaymentRepository repository = new InMemoryPaymentRepository();

  @Test
  void savedPaymentCanBeFoundById() {
    UUID id = UUID.randomUUID();
    Payment payment = new Payment(id, PaymentStatus.AUTHORIZED, "1111", 4, 2027,
        "GBP", 1050L, "auth-code", Instant.now());

    repository.save(payment);

    assertThat(repository.findById(id)).contains(payment);
  }

  @Test
  void unknownIdReturnsEmpty() {
    assertThat(repository.findById(UUID.randomUUID())).isEmpty();
  }

  @Test
  void paymentCannotBeConstructedWithRejectedStatus() {
    assertThatThrownBy(() -> new Payment(UUID.randomUUID(), PaymentStatus.REJECTED, "1111",
        4, 2027, "GBP", 1050L, null, Instant.now()))
        .isInstanceOf(IllegalArgumentException.class);
  }
}