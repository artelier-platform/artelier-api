package com.artelier.api.integration.wompi.dto.request;

import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * Pair of acceptance tokens required by Wompi to create a transaction.
 *
 * <p>Both values are obtained from the Wompi merchant endpoint and cached for
 * the lifetime of the merchant configuration.</p>
 */
@Data
@AllArgsConstructor
public class WompiAcceptanceTokens {

    /**
     * Acceptance token for the general terms and conditions.
     */
    private String acceptanceToken;

    /**
     * Acceptance token for the personal data authorization.
     */
    private String acceptPersonalAuth;
}