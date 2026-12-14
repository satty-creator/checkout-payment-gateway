package com.checkout.payment.gateway.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.TestMetricsConfig;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import com.checkout.payment.gateway.exception.PaymentNotFoundException;
import com.checkout.payment.gateway.service.PaymentService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PaymentsController.class)
@Import(TestMetricsConfig.class)
class PaymentsControllerGetTest {

  @Autowired
  private MockMvc mvc;

  @MockBean
  private PaymentService paymentService;

  @Test
  void knownPaymentReturns200WithSnakeCaseBody() throws Exception {
    UUID id = UUID.randomUUID();
    Payment payment = new Payment(id, PaymentStatus.AUTHORIZED, "4321", 12, 2027,
        "GBP", 1050L, "auth-code", Instant.now());
    when(paymentService.getPayment(id)).thenReturn(payment);

    mvc.perform(get("/payments/" + id))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id.toString()))
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.card_number_last_four").value("4321"))
        .andExpect(jsonPath("$.expiry_month").value(12))
        .andExpect(jsonPath("$.expiry_year").value(2027))
        .andExpect(jsonPath("$.currency").value("GBP"))
        .andExpect(jsonPath("$.amount").value(1050))
        .andExpect(jsonPath("$.authorization_code").doesNotExist());
  }

  @Test
  void unknownPaymentReturns404() throws Exception {
    UUID id = UUID.randomUUID();
    when(paymentService.getPayment(id)).thenThrow(new PaymentNotFoundException(id));

    mvc.perform(get("/payments/" + id))
        .andExpect(status().isNotFound());
  }

  @Test
  void nonUuidPathReturns400() throws Exception {
    mvc.perform(get("/payments/not-a-uuid"))
        .andExpect(status().isBadRequest());
  }
}