package com.artelier.api.integration.wompi.service;

import com.artelier.api.integration.wompi.dto.request.WompiAcceptanceTokens;

/**
 * Service contract for retrieving the merchant acceptance tokens required by
 * Wompi to create transactions.
 *
 * @see com.artelier.api.integration.wompi.service.impl.WompiAcceptanceTokenServiceImpl
 */
public interface WompiAcceptanceTokenService {

    /**
     * Returns the acceptance tokens for the merchant configured in
     * {@link com.artelier.api.shared.config.properties.WompiProperties}.
     *
     * @return the acceptance and personal-data authorization tokens; never {@code null}
     * @throws com.artelier.api.integration.wompi.exception.WompiException if the
     *         merchant lookup fails
     */
    WompiAcceptanceTokens getTokens();
}