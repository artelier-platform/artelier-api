package com.artelier.api.integration.wompi.dto.request;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
@JsonIgnoreProperties(value = "type", allowGetters = true)
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(name = "CardPaymentMethod", description = "Credit or debit card payment.")
public class CardPaymentMethod implements PaymentMethodBody {
    @NotBlank
    @Schema(description = "Card token generated previously by Wompi.",
            example = "tok_prod_123456")
    private String token;
    @Min(1)
    @Schema(description = "Number of installments selected by the customer.",
            example = "1")
    private Integer installments;

    @JsonProperty("type")
    @Schema(description = "Payment method type.", example = "CARD",
            requiredMode = Schema.RequiredMode.REQUIRED)
    public String getType() {
        return "CARD";
    }
}
