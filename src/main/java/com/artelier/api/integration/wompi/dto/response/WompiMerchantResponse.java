package com.artelier.api.integration.wompi.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

/**
 * Response payload from the Wompi {@code /merchants/{key}} endpoint.
 *
 * <p>Only the presigned acceptance blocks are modelled because they carry the
 * tokens required to create transactions.</p>
 */
@Data
public class WompiMerchantResponse {

    private MerchantData data;

    /**
     * Merchant data payload.
     */
    @Data
    public static class MerchantData {

        @JsonProperty("presigned_acceptance")
        private PresignedAcceptance presignedAcceptance;

        @JsonProperty("presigned_personal_data_auth")
        private PresignedPersonalDataAuth presignedPersonalDataAuth;
    }

    /**
     * General terms and conditions acceptance block.
     */
    @Data
    public static class PresignedAcceptance {

        @JsonProperty("acceptance_token")
        private String acceptanceToken;

        private String permalink;
        private String type;
    }

    /**
     * Personal data authorization acceptance block.
     */
    @Data
    public static class PresignedPersonalDataAuth {

        @JsonProperty("acceptance_token")
        private String acceptanceToken;

        private String permalink;
        private String type;
    }
}