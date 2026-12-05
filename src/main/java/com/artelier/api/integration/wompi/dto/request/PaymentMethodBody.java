package com.artelier.api.integration.wompi.dto.request;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import io.swagger.v3.oas.annotations.media.DiscriminatorMapping;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Marker interface for the polymorphic payment method payload accepted by the
 * Wompi {@code /transactions} endpoint.
 *
 * <p>Jackson resolves the concrete subtype using the {@code type} property on
 * the payload:</p>
 * <ul>
 *   <li>{@code CARD} → {@link CardPaymentMethod}</li>
 *   <li>{@code NEQUI} → {@link NequiPaymentMethod}</li>
 *   <li>{@code PSE} → {@link PsePaymentMethod}</li>
 * </ul>
 *
 * <p>Swagger renders the discriminator mapping so API consumers can pick the
 * right shape from the documentation.</p>
 */
@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.EXISTING_PROPERTY,
        property = "type",
        visible = true
)
@JsonSubTypes({
        @JsonSubTypes.Type(value = CardPaymentMethod.class, name = "CARD"),
        @JsonSubTypes.Type(value = NequiPaymentMethod.class, name = "NEQUI"),
        @JsonSubTypes.Type(value = PsePaymentMethod.class, name = "PSE")
})
@Schema(
        description = "Payment method information.",
        discriminatorProperty = "type",
        discriminatorMapping = {
                @DiscriminatorMapping(value = "CARD", schema = CardPaymentMethod.class),
                @DiscriminatorMapping(value = "NEQUI", schema = NequiPaymentMethod.class),
                @DiscriminatorMapping(value = "PSE", schema = PsePaymentMethod.class)
        }
)
public interface PaymentMethodBody {
}