package com.artelier.api.integration.wompi.dto.response;

import lombok.Data;

import java.util.List;

/**
 * Wrapper response for the Wompi {@code /pse/financial_institutions} endpoint.
 */
@Data
public class WompiFinancialInstitutionsListResponse {

    private List<WompiFinancialInstitutionsResponse> data;
}