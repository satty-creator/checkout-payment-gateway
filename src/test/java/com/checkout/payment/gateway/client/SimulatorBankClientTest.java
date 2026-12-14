package com.checkout.payment.gateway.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.checkout.payment.gateway.configuration.BankProperties;
import com.checkout.payment.gateway.exception.BankErrorException;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.service.PaymentMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.SocketTimeoutException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.response.MockRestResponseCreators;
import org.springframework.web.client.RestTemplate;

class SimulatorBankClientTest {

  private RestTemplate restTemplate;
  private MockRestServiceServer server;
  private SimulatorBankClient client;
  private SimpleMeterRegistry meterRegistry;

  private static final CardDetails CARD = new CardDetails("4111111111111111", 4, 2027, "123");

  @BeforeEach
  void setUp() {
    restTemplate = new RestTemplate();
    server = MockRestServiceServer.createServer(restTemplate);
    BankProperties props = new BankProperties(
        "http://localhost:8080", Duration.ofSeconds(2), Duration.ofSeconds(5));
    meterRegistry = new SimpleMeterRegistry();
    client = new SimulatorBankClient(restTemplate, props, new PaymentMetrics(meterRegistry));
  }

  @Test
  void sendsZeroPaddedExpiryAndFullPanThenMapsAuthorized() {
    server.expect(requestTo("http://localhost:8080/payments"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.card_number").value("4111111111111111"))
        .andExpect(jsonPath("$.expiry_date").value("04/2027"))
        .andExpect(jsonPath("$.currency").value("GBP"))
        .andExpect(jsonPath("$.amount").value(1050))
        .andExpect(jsonPath("$.cvv").value("123"))
        .andRespond(withSuccess(
            "{\"authorized\":true,\"authorization_code\":\"abc\"}", MediaType.APPLICATION_JSON));

    BankAuthorization auth = client.authorize(CARD, 1050L, "GBP");

    assertThat(auth.authorized()).isTrue();
    assertThat(auth.authorizationCode()).isEqualTo("abc");
    assertThat(meterRegistry.timer("bank.request.duration", "status", "200").count())
        .isEqualTo(1L);
    server.verify();
  }

  @Test
  void declinedNormalizesEmptyAuthorizationCodeToNull() {
    server.expect(requestTo("http://localhost:8080/payments"))
        .andRespond(withSuccess(
            "{\"authorized\":false,\"authorization_code\":\"\"}", MediaType.APPLICATION_JSON));

    BankAuthorization auth = client.authorize(CARD, 1050L, "GBP");

    assertThat(auth.authorized()).isFalse();
    assertThat(auth.authorizationCode()).isNull();
  }

  @Test
  void serviceUnavailableMapsToBankUnavailable() {
    server.expect(requestTo("http://localhost:8080/payments"))
        .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

    assertThatThrownBy(() -> client.authorize(CARD, 1050L, "GBP"))
        .isInstanceOf(BankUnavailableException.class);
  }

  @Test
  void readTimeoutMapsToBankTimeout() {
    server.expect(requestTo("http://localhost:8080/payments"))
        .andRespond(MockRestResponseCreators.withException(new SocketTimeoutException("timeout")));

    assertThatThrownBy(() -> client.authorize(CARD, 1050L, "GBP"))
        .isInstanceOf(BankTimeoutException.class);
  }

  @Test
  void badRequestMapsToBankError() {
    server.expect(requestTo("http://localhost:8080/payments"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST));

    assertThatThrownBy(() -> client.authorize(CARD, 1050L, "GBP"))
        .isInstanceOf(BankErrorException.class);
  }

  @Test
  void missingAuthorizedFieldMapsToBankError() {
    server.expect(requestTo("http://localhost:8080/payments"))
        .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.authorize(CARD, 1050L, "GBP"))
        .isInstanceOf(BankErrorException.class);
  }

  @Test
  void unreadableSuccessBodyMapsToUnknownAndIsStillTimed() {
    // A 200 whose body cannot be parsed may still mean the bank authorized, so the outcome
    // is unknown (504), not a definite error (500). The call must still be recorded.
    server.expect(requestTo("http://localhost:8080/payments"))
        .andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> client.authorize(CARD, 1050L, "GBP"))
        .isInstanceOf(BankTimeoutException.class);
    assertThat(meterRegistry.timer("bank.request.duration", "status", "DECODE_ERROR").count())
        .isEqualTo(1L);
    server.verify();
  }
}