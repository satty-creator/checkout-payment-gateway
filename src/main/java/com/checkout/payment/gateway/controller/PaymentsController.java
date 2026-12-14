package com.checkout.payment.gateway.controller;

import com.checkout.payment.gateway.model.CardDetails;
import com.checkout.payment.gateway.model.Payment;
import com.checkout.payment.gateway.model.PaymentMapper;
import com.checkout.payment.gateway.model.PaymentRequest;
import com.checkout.payment.gateway.model.PaymentResponse;
import com.checkout.payment.gateway.service.PaymentService;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/payments")
public class PaymentsController {

  private final PaymentService paymentService;

  public PaymentsController(PaymentService paymentService) {
    this.paymentService = paymentService;
  }

  @GetMapping("/{id}")
  public ResponseEntity<PaymentResponse> getById(@PathVariable UUID id) {
    return ResponseEntity.ok(PaymentMapper.toResponse(paymentService.getPayment(id)));
  }

  @PostMapping
  public ResponseEntity<PaymentResponse> create(
      @Valid @RequestBody PaymentRequest request,
      @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
    CardDetails card = new CardDetails(
        request.cardNumber(), request.expiryMonth(), request.expiryYear(), request.cvv());
    Payment payment =
        paymentService.process(card, request.amount(), request.currency(), idempotencyKey);
    URI location = URI.create("/payments/" + payment.id());
    return ResponseEntity.created(location).body(PaymentMapper.toResponse(payment));
  }
}