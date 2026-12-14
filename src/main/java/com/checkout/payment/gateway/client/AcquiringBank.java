package com.checkout.payment.gateway.client;

import com.checkout.payment.gateway.model.BankAuthorization;
import com.checkout.payment.gateway.model.CardDetails;

public interface AcquiringBank {

  BankAuthorization authorize(CardDetails card, long amount, String currency);
}