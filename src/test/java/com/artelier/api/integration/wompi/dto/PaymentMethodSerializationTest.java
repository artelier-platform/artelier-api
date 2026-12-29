package com.artelier.api.integration.wompi.dto;

import com.artelier.api.integration.wompi.dto.request.CardPaymentMethod;
import com.artelier.api.integration.wompi.dto.request.NequiPaymentMethod;
import com.artelier.api.integration.wompi.dto.request.PsePaymentMethod;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PaymentMethodSerializationTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void everyPaymentMethodSendsItsType() {
        assertEquals("CARD", objectMapper.valueToTree(new CardPaymentMethod()).path("type").asText());
        assertEquals("NEQUI", objectMapper.valueToTree(new NequiPaymentMethod()).path("type").asText());
        assertEquals("PSE", objectMapper.valueToTree(new PsePaymentMethod()).path("type").asText());
    }
}
