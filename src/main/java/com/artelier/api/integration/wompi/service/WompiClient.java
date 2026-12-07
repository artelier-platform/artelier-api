package com.artelier.api.integration.wompi.service;

import com.artelier.api.integration.wompi.config.WompiFeignConfig;
import com.artelier.api.integration.wompi.dto.request.WompiTransactionRequest;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsListResponse;
import com.artelier.api.integration.wompi.dto.response.WompiMerchantResponse;
import com.artelier.api.integration.wompi.dto.response.WompiTransactionResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Spring Cloud OpenFeign client for the Wompi payment gateway REST API.
 *
 * <p>Authentication is injected through {@link WompiFeignConfig}, which adds a
 * Bearer token built from the configured private key. Errors are translated to
 * {@link com.artelier.api.integration.wompi.exception.WompiException} through
 * the Feign {@code ErrorDecoder} registered by the same configuration.</p>
 *
 * <p>The base URL is resolved from the {@code wompi.base-url} property.</p>
 */
@SuppressWarnings("unused")
@FeignClient(
        name = "wompi",
        url = "${wompi.base-url}",
        configuration = WompiFeignConfig.class
)
public interface WompiClient {

    /**
     * Retrieves the merchant profile, including the presigned acceptance tokens
     * required to create a transaction.
     *
     * @param key the merchant public key
     * @return the merchant data
     */
    @SuppressWarnings("unused")
    @GetMapping("/merchants/{key}")
    WompiMerchantResponse getMerchant(@PathVariable("key") String key);

    /**
     * Creates a new transaction on Wompi.
     *
     * @param request the transaction payload
     * @return the created transaction
     */
    @SuppressWarnings("unused")
    @PostMapping("/transactions")
    WompiTransactionResponse createTransaction(@RequestBody WompiTransactionRequest request);

    /**
     * Lists the financial institutions supported by Wompi for PSE payments.
     *
     * @return the financial institutions wrapper
     */
    @SuppressWarnings("unused")
    @GetMapping("/pse/financial_institutions")
    WompiFinancialInstitutionsListResponse getFinancialInstitutions();
}