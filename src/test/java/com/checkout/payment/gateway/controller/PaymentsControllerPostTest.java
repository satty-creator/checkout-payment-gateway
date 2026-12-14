package com.checkout.payment.gateway.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.exception.BankErrorException;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.configuration.ClockConfig;
import com.checkout.payment.gateway.configuration.JacksonConfig;
import com.checkout.payment.gateway.configuration.PaymentProperties;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentStatus;
import com.checkout.payment.gateway.service.PaymentService;
import java.time.Instant;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PaymentsController.class)
@Import({ClockConfig.class, JacksonConfig.class, com.checkout.payment.gateway.TestMetricsConfig.class})
@EnableConfigurationProperties(PaymentProperties.class)
class PaymentsControllerPostTest {

  @Autowired
  private MockMvc mvc;

  @MockBean
  private PaymentService paymentService;

  private static final String VALID =
      "{\"card_number\":\"4111111111111111\",\"expiry_month\":12,\"expiry_year\":2030,"
          + "\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\"}";

  private org.springframework.test.web.servlet.ResultActions postValid() throws Exception {
    return mvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON).content(VALID));
  }

  @Test
  void authorizedReturns201WithLocationAndStatus() throws Exception {
    UUID id = UUID.randomUUID();
    Payment payment = new Payment(id, PaymentStatus.AUTHORIZED, "1111", 12, 2030,
        "GBP", 1050L, "auth-1", Instant.now());
    when(paymentService.process(any(), anyLong(), anyString(), any())).thenReturn(payment);

    postValid()
        .andExpect(status().isCreated())
        .andExpect(header().string("Location", Matchers.endsWith("/payments/" + id)))
        .andExpect(jsonPath("$.status").value("Authorized"))
        .andExpect(jsonPath("$.card_number_last_four").value("1111"))
        .andExpect(jsonPath("$.id").value(id.toString()));
  }

  @Test
  void declinedReturns201WithDeclinedStatus() throws Exception {
    UUID id = UUID.randomUUID();
    Payment payment = new Payment(id, PaymentStatus.DECLINED, "1111", 12, 2030,
        "GBP", 1050L, null, Instant.now());
    when(paymentService.process(any(), anyLong(), anyString(), any())).thenReturn(payment);

    postValid()
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.status").value("Declined"));
  }

  @Test
  void bankUnavailableMapsTo502() throws Exception {
    when(paymentService.process(any(), anyLong(), anyString(), any()))
        .thenThrow(new BankUnavailableException("down"));

    postValid().andExpect(status().isBadGateway());
  }

  @Test
  void bankTimeoutMapsTo504() throws Exception {
    when(paymentService.process(any(), anyLong(), anyString(), any()))
        .thenThrow(new BankTimeoutException("timeout"));

    postValid().andExpect(status().isGatewayTimeout());
  }

  @Test
  void bankErrorMapsTo500() throws Exception {
    when(paymentService.process(any(), anyLong(), anyString(), any()))
        .thenThrow(new BankErrorException("bad"));

    postValid().andExpect(status().isInternalServerError());
  }

  @Test
  void idempotencyKeyHeaderIsForwardedToService() throws Exception {
    UUID id = UUID.randomUUID();
    Payment payment = new Payment(id, PaymentStatus.AUTHORIZED, "1111", 12, 2030,
        "GBP", 1050L, "auth-1", Instant.now());
    when(paymentService.process(any(), anyLong(), anyString(), any())).thenReturn(payment);

    mvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON)
            .header("Idempotency-Key", "abc-123").content(VALID))
        .andExpect(status().isCreated());

    verify(paymentService).process(any(), anyLong(), anyString(), eq("abc-123"));
  }
}