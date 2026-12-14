package com.checkout.payment.gateway.controller;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.checkout.payment.gateway.configuration.ClockConfig;
import com.checkout.payment.gateway.configuration.JacksonConfig;
import com.checkout.payment.gateway.configuration.PaymentProperties;
import com.checkout.payment.gateway.service.PaymentService;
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
class PaymentsControllerPostValidationTest {

  @Autowired
  private MockMvc mvc;

  @MockBean
  private PaymentService paymentService;

  private static final String VALID =
      "{\"card_number\":\"4111111111111111\",\"expiry_month\":12,\"expiry_year\":2030,"
          + "\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\"}";

  private org.springframework.test.web.servlet.ResultActions postJson(String body) throws Exception {
    return mvc.perform(post("/payments").contentType(MediaType.APPLICATION_JSON).content(body));
  }

  @Test
  void missingCardNumberIsRejectedAsRequired() throws Exception {
    String body = "{\"expiry_month\":12,\"expiry_year\":2030,\"currency\":\"GBP\","
        + "\"amount\":1050,\"cvv\":\"123\"}";

    postJson(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.payment_status").value("Rejected"))
        .andExpect(jsonPath("$.errors[*].code", hasItem("card_number_required")));
  }

  @Test
  void malformedCardNumberIsRejectedWithoutEchoingValue() throws Exception {
    String body = "{\"card_number\":\"4111\",\"expiry_month\":12,\"expiry_year\":2030,"
        + "\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\"}";

    postJson(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.payment_status").value("Rejected"))
        .andExpect(jsonPath("$.errors[*].code", hasItem("card_number_invalid")))
        .andExpect(content().string(org.hamcrest.Matchers.not(
            org.hamcrest.Matchers.containsString("4111"))));
  }

  @Test
  void unsupportedCurrencyIsRejected() throws Exception {
    String body = "{\"card_number\":\"4111111111111111\",\"expiry_month\":12,\"expiry_year\":2030,"
        + "\"currency\":\"JPY\",\"amount\":1050,\"cvv\":\"123\"}";

    postJson(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[*].code", hasItem("currency_unsupported")));
  }

  @Test
  void nonPositiveAmountIsRejected() throws Exception {
    String body = "{\"card_number\":\"4111111111111111\",\"expiry_month\":12,\"expiry_year\":2030,"
        + "\"currency\":\"GBP\",\"amount\":0,\"cvv\":\"123\"}";

    postJson(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[*].code", hasItem("amount_invalid")));
  }

  @Test
  void pastExpiryIsRejectedWithExpiryCode() throws Exception {
    String body = "{\"card_number\":\"4111111111111111\",\"expiry_month\":1,\"expiry_year\":2020,"
        + "\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\"}";

    postJson(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errors[*].code", hasItem("expiry_invalid")))
        .andExpect(jsonPath("$.errors[*].field", hasItem("expiry_month")));
  }

  @Test
  void cardNumberSentAsJsonNumberIsRejectedWithoutLeak() throws Exception {
    String body = "{\"card_number\":4111111111111111,\"expiry_month\":12,\"expiry_year\":2030,"
        + "\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\"}";

    postJson(body)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.payment_status").value("Rejected"))
        .andExpect(content().string(org.hamcrest.Matchers.not(
            org.hamcrest.Matchers.containsString("4111111111111111"))));
  }

  @Test
  void floatAmountIsRejected() throws Exception {
    String body = "{\"card_number\":\"4111111111111111\",\"expiry_month\":12,\"expiry_year\":2030,"
        + "\"currency\":\"GBP\",\"amount\":10.50,\"cvv\":\"123\"}";

    postJson(body).andExpect(status().isBadRequest());
  }

  @Test
  void unknownExtraFieldIsNotAValidationError() throws Exception {
    String body = "{\"card_number\":\"4111111111111111\",\"expiry_month\":12,\"expiry_year\":2030,"
        + "\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\",\"extra_field\":\"ignored\"}";

    // Valid payload (plus an unknown field) passes validation and reaches the
    // Task-6 stub, which throws -> 500. The point: it is NOT rejected as a 400.
    postJson(body).andExpect(status().isInternalServerError());
  }
}