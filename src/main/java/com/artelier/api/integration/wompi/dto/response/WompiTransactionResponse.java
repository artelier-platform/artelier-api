package com.artelier.api.integration.wompi.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * Response payload from the Wompi {@code /transactions} endpoint.
 *
 * <p>Only the fields the Artelier payment flow uses are modelled. Unknown
 * properties sent by Wompi are ignored.</p>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class WompiTransactionResponse {

    private TransactionData data;

    /**
     * Core transaction data returned by Wompi.
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class TransactionData {

        private String id;
        private String reference;
        private String status;

        @JsonProperty("status_message")
        private String statusMessage;

        @JsonProperty("amount_in_cents")
        private Long amountInCents;

        private String currency;

        @JsonProperty("payment_method_type")
        private String paymentMethodType;

        @JsonProperty("payment_method")
        private PaymentMethodData paymentMethod;
    }

    /**
     * Payment method data returned by Wompi. Only present for some methods.
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class PaymentMethodData {

        private String type;
        private ExtraData extra;
    }

    /**
     * Extra payment method fields. For PSE, {@link #asyncPaymentUrl} carries the
     * URL the customer must be redirected to.
     */
    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class ExtraData {

        @JsonProperty("async_payment_url")
        private String asyncPaymentUrl;

        @JsonProperty("qr_image")
        private String qrImage;

        @JsonProperty("qr_id")
        private String qrId;
    }
}