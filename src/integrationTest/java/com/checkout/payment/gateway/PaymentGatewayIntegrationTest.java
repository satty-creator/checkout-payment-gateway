package com.checkout.payment.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/**
 * End-to-end test against the real bank simulator. Requires {@code docker compose up}
 * (simulator on :8080). Excluded from the default {@code test} task; run with
 * {@code ./gradlew integrationTest}.
 *
 * <p>The simulator decides the outcome from the last digit of the card number:
 * odd -> authorized, even -> declined, 0 -> 503.
 */
@SpringBootTest(webEnvironment = RANDOM_PORT)
class PaymentGatewayIntegrationTest {

  @Autowired
  private TestRestTemplate rest;

  private static HttpEntity<String> request(String cardNumber) {
    String body = "{\"card_number\":\"" + cardNumber + "\",\"expiry_month\":12,"
        + "\"expiry_year\":2030,\"currency\":\"GBP\",\"amount\":1050,\"cvv\":\"123\"}";
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    return new HttpEntity<>(body, headers);
  }

  @Test
  void authorizedPaymentIsStoredAndRetrievableWithoutLeakingAuthCode() {
    ResponseEntity<JsonNode> post =
        rest.postForEntity("/payments", request("2222405343248111"), JsonNode.class);

    assertThat(post.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    JsonNode created = post.getBody();
    assertThat(created).isNotNull();
    assertThat(created.get("status").asText()).isEqualTo("Authorized");
    assertThat(created.has("authorization_code")).isFalse();

    String id = created.get("id").asText();
    ResponseEntity<JsonNode> get = rest.getForEntity("/payments/" + id, JsonNode.class);

    assertThat(get.getStatusCode()).isEqualTo(HttpStatus.OK);
    JsonNode got = get.getBody();
    assertThat(got).isNotNull();
    assertThat(got.get("card_number_last_four").asText()).isEqualTo("8111");
    assertThat(got.get("expiry_month").asInt()).isEqualTo(12);
    assertThat(got.get("expiry_year").asInt()).isEqualTo(2030);
    assertThat(got.get("currency").asText()).isEqualTo("GBP");
    assertThat(got.get("amount").asLong()).isEqualTo(1050L);
    assertThat(got.has("authorization_code")).isFalse();
  }

  @Test
  void declinedCardReturns201WithDeclinedStatus() {
    ResponseEntity<JsonNode> post =
        rest.postForEntity("/payments", request("2222405343248112"), JsonNode.class);

    assertThat(post.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(post.getBody()).isNotNull();
    assertThat(post.getBody().get("status").asText()).isEqualTo("Declined");
  }

  @Test
  void unavailableBankReturns502() {
    ResponseEntity<JsonNode> post =
        rest.postForEntity("/payments", request("2222405343248110"), JsonNode.class);

    assertThat(post.getStatusCode()).isEqualTo(HttpStatus.BAD_GATEWAY);
  }
}