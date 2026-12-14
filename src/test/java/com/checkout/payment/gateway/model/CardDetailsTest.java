package com.checkout.payment.gateway.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CardDetailsTest {

  @Test
  void lastFourReturnsFinalFourDigits() {
    CardDetails card = new CardDetails("4111111111111111", 4, 2027, "123");

    assertThat(card.lastFour()).isEqualTo("1111");
  }

  @Test
  void toStringRevealsNeitherPanNorCvv() {
    CardDetails card = new CardDetails("4111111111111111", 4, 2027, "123");

    assertThat(card.toString())
        .doesNotContain("4111111111111111")
        .doesNotContain("123");
  }
}