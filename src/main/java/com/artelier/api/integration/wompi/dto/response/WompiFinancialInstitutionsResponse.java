package com.artelier.api.integration.wompi.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * Single financial institution returned by Wompi for PSE payments.
 */
@Data
@Schema(
        name = "WompiFinancialInstitutionsResponse",
        description = "Financial institution (bank) available for PSE payments"
)
public class WompiFinancialInstitutionsResponse {

    @JsonProperty("financial_institution_code")
    @Schema(
            description = "Institution code to send when creating a PSE payment",
            example = "1007",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    private String code;

    @JsonProperty("financial_institution_name")
    @Schema(
            description = "Display name of the institution",
            example = "BANCOLOMBIA",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    private String name;
}