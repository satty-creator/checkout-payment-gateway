package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.configuration.BankProperties;
import com.checkout.payment.gateway.exception.BankErrorException;
import com.checkout.payment.gateway.exception.BankTimeoutException;
import com.checkout.payment.gateway.exception.BankUnavailableException;
import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.BankPaymentRequest;
import com.checkout.payment.gateway.model.BankPaymentResponse;
import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.service.PaymentMetrics;
import java.net.ConnectException;
import java.net.UnknownHostException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

@Component
public class SimulatorBankClient implements AcquiringBank {

  private static final Logger LOG = LoggerFactory.getLogger(SimulatorBankClient.class);
  private static final int SERVICE_UNAVAILABLE = 503;

  private final RestTemplate restTemplate;
  private final String paymentsUrl;
  private final PaymentMetrics metrics;

  public SimulatorBankClient(RestTemplate restTemplate, BankProperties bankProperties,
      PaymentMetrics metrics) {
    this.restTemplate = restTemplate;
    this.paymentsUrl = bankProperties.baseUrl() + "/payments";
    this.metrics = metrics;
  }

  @Override
  public BankAuthorization authorize(CardDetails card, long amount, String currency) {
    BankPaymentRequest body = new BankPaymentRequest(
        card.pan(), expiryDate(card), currency, amount, card.cvv());

    long start = System.nanoTime();
    try {
      ResponseEntity<BankPaymentResponse> response =
          restTemplate.postForEntity(paymentsUrl, body, BankPaymentResponse.class);
      observe(String.valueOf(response.getStatusCode().value()), start);
      return toAuthorization(response.getBody());
    } catch (HttpStatusCodeException ex) {
      String status = String.valueOf(ex.getStatusCode().value());
      observe(status, start);
      throw mapStatus(ex);
    } catch (ResourceAccessException ex) {
      observe("NONE", start);
      throw mapTransport(ex);
    } catch (RestClientException ex) {
      // A response arrived but its body could not be read (e.g. unparseable JSON on a 200).
      // The bank may have authorized, so the outcome is unknown, not a definite error — and
      // the call is still recorded so it is not invisible to monitoring.
      observe("DECODE_ERROR", start);
      throw new BankTimeoutException("Bank response could not be read", ex);
    }
  }

  private void observe(String bankStatus, long startNanos) {
    long latencyMs = elapsedMs(startNanos);
    metrics.recordBankCall(bankStatus, latencyMs);
    LOG.info("bank call bankStatus={} latencyMs={}", bankStatus, latencyMs);
  }

  private static long elapsedMs(long startNanos) {
    return (System.nanoTime() - startNanos) / 1_000_000;
  }

  private static BankAuthorization toAuthorization(BankPaymentResponse response) {
    if (response == null || response.authorized() == null) {
      throw new BankErrorException("Bank response was missing the authorized field");
    }
    String code = response.authorizationCode();
    String normalized = (code == null || code.isBlank()) ? null : code;
    return new BankAuthorization(response.authorized(), normalized);
  }

  private static RuntimeException mapStatus(HttpStatusCodeException ex) {
    HttpStatusCode status = ex.getStatusCode();
    if (status.value() == SERVICE_UNAVAILABLE) {
      return new BankUnavailableException("Bank returned 503 Service Unavailable", ex);
    }
    if (status.is5xxServerError()) {
      // Outcome unknown: the bank may or may not have processed the payment.
      return new BankTimeoutException("Bank returned an unexpected " + status.value(), ex);
    }
    return new BankErrorException("Bank rejected the request with " + status.value(), ex);
  }

  private static RuntimeException mapTransport(ResourceAccessException ex) {
    Throwable cause = ex.getCause();
    if (cause instanceof ConnectException || cause instanceof UnknownHostException) {
      // Never connected: the bank did not process the payment.
      return new BankUnavailableException("Could not reach the bank", ex);
    }
    // Read timeout or mid-response reset: outcome is unknown.
    return new BankTimeoutException("Lost contact with the bank mid-request", ex);
  }

  private static String expiryDate(CardDetails card) {
    return String.format("%02d/%d", card.expiryMonth(), card.expiryYear());
  }
}