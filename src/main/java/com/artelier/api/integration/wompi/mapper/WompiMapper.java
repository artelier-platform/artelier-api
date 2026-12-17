package com.artelier.api.integration.wompi.mapper;

import com.artelier.api.integration.wompi.dto.request.PaymentMethodBody;
import com.artelier.api.integration.wompi.dto.request.PsePaymentMethod;
import com.artelier.api.integration.wompi.dto.request.WompiAcceptanceTokens;
import com.artelier.api.integration.wompi.dto.request.WompiTransactionRequest;
import com.artelier.api.payment.dto.request.PaymentRequest;
import org.springframework.stereotype.Component;

/**
 * Assembles {@link WompiTransactionRequest} instances from the values already
 * resolved by the payment service.
 *
 * <p>This is not a MapStruct mapper: the request construction has conditional
 * logic (PSE-specific client IP injection and customer data) that MapStruct
 * cannot express cleanly. Keeping it as a small, injectable component makes it
 * testable in isolation and removes the assembly logic from the service.</p>
 */
@Component
public class WompiMapper {

    private static final String CURRENCY = "COP";

    /**
     * Builds a Wompi transaction request from the acceptance tokens, integrity
     * signature, order-derived data, and the client-supplied payment method.
     *
     * <p>For PSE transactions, the {@code referenceOne} field is used by Wompi
     * as the client IP for fraud analysis; if the client omitted it, the
     * request's originating IP is injected. The same PSE branch also forwards
     * the optional customer data (full name and phone) required by the PSE
     * flow.</p>
     *
     * @param tokens        acceptance tokens fetched from Wompi for the current merchant
     * @param amountInCents the transaction amount in cents
     * @param reference     the unique payment reference (also used for the integrity signature)
     * @param signature     the integrity signature for the given reference and amount
     * @param customerEmail the verified primary email of the order owner
     * @param request       the client-supplied payment payload
     * @param clientIp      the originating client IP
     * @param redirectUrl   the redirect URL configured for the merchant
     * @return the fully built Wompi transaction request
     */
    public WompiTransactionRequest toTransactionRequest(
            WompiAcceptanceTokens tokens,
            long amountInCents,
            String reference,
            String signature,
            String customerEmail,
            PaymentRequest request,
            String clientIp,
            String redirectUrl
    ) {
        PaymentMethodBody paymentMethod = request.paymentMethod();

        if (paymentMethod instanceof PsePaymentMethod pse
                && (pse.getReferenceOne() == null || pse.getReferenceOne().isBlank())) {
            pse.setReferenceOne(clientIp);
        }

        WompiTransactionRequest.WompiTransactionRequestBuilder builder = WompiTransactionRequest.builder()
                .acceptanceToken(tokens.getAcceptanceToken())
                .acceptPersonalAuth(tokens.getAcceptPersonalAuth())
                .amountInCents(amountInCents)
                .currency(CURRENCY)
                .customerEmail(customerEmail)
                .reference(reference)
                .signature(signature)
                .paymentMethod(paymentMethod)
                .redirectUrl(redirectUrl)
                .ip(clientIp);

        if (paymentMethod instanceof PsePaymentMethod && request.customerData() != null) {
            builder.customerData(
                    WompiTransactionRequest.CustomerData.builder()
                            .fullName(request.customerData().fullName())
                            .phoneNumber(request.customerData().phoneNumber())
                            .build()
            );
        }

        return builder.build();
    }
}