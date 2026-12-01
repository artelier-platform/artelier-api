package com.artelier.api.integration.wompi.service.impl;

import com.artelier.api.integration.wompi.dto.request.WompiAcceptanceTokens;
import com.artelier.api.integration.wompi.dto.response.WompiMerchantResponse;
import com.artelier.api.integration.wompi.service.WompiAcceptanceTokenService;
import com.artelier.api.integration.wompi.service.WompiClient;
import com.artelier.api.shared.config.properties.WompiProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Default {@link WompiAcceptanceTokenService} implementation that retrieves and
 * caches the merchant acceptance tokens required to create transactions.
 *
 * <p>Two tokens are fetched per merchant:</p>
 * <ul>
 *   <li>{@code acceptanceToken}: the general terms and conditions acceptance.</li>
 *   <li>{@code acceptPersonalAuth}: the personal data authorization acceptance.</li>
 * </ul>
 *
 * <p>Results are cached under the {@code wompiTokens} cache because the tokens
 * rarely change and every transaction creation requires them.</p>
 *
 * <p>The public key used to identify the merchant is sourced from
 * {@link WompiProperties}.</p>
 */
@Service
@RequiredArgsConstructor
public class WompiAcceptanceTokenServiceImpl implements WompiAcceptanceTokenService {

    private final WompiClient wompiClient;
    private final WompiProperties wompi;

    /**
     * {@inheritDoc}
     *
     * <p>The result is cached to avoid a network round-trip on every payment
     * attempt. The cache is invalidated only through external configuration
     * (TTL or eviction policy) since tokens are effectively static per merchant.</p>
     */
    @Override
    @Cacheable("wompiTokens")
    public WompiAcceptanceTokens getTokens() {
        WompiMerchantResponse merchant = wompiClient.getMerchant(wompi.getPublicKey());

        String acceptanceToken = merchant.getData()
                .getPresignedAcceptance()
                .getAcceptanceToken();

        String acceptPersonalAuth = merchant.getData()
                .getPresignedPersonalDataAuth()
                .getAcceptanceToken();

        return new WompiAcceptanceTokens(acceptanceToken, acceptPersonalAuth);
    }
}