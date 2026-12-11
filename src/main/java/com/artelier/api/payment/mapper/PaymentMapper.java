package com.artelier.api.payment.mapper;

import com.artelier.api.integration.wompi.enums.PaymentStatus;
import com.artelier.api.order.entity.Order;
import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.payment.entity.Payment;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

import java.math.BigDecimal;

/**
 * MapStruct mapper converting between {@link Payment} entities and their
 * response DTOs.
 *
 * <p>For the response direction, only {@code orderId} needs an explicit
 * mapping: the rest of the fields (id, reference, status, amount,
 * paymentMethod, redirectUrl, paidAt, wompiTransactionId) share the same name
 * and type on both sides and are copied automatically.</p>
 *
 * <p>For the creation direction, the {@code order}, {@code amount},
 * {@code status}, {@code reference}, {@code wompiTransactionId}, and
 * {@code redirectUrl} are passed explicitly by the service because they are
 * resolved or computed outside the mapper (order lookup, amount in major
 * units, initial PENDING status, generated reference, Wompi transaction id,
 * and async redirect URL). The {@code id}, {@code createdAt}, {@code paidAt},
 * and {@code paymentMethod} are left out: the id and createdAt are generated
 * by JPA, paidAt is set only when the payment is approved, and the payment
 * method is resolved from the webhook later.</p>
 *
 * <p>The mapper is stateless and thread-safe; MapStruct generates an
 * implementation annotated with {@code @Component} (via
 * {@code componentModel = "spring"}), so it can be injected like any other
 * Spring bean.</p>
 *
 * @see Payment
 * @see PaymentResponse
 */
@Mapper(componentModel = "spring")
public interface PaymentMapper {

    /**
     * Converts a payment entity to its response DTO.
     *
     * @param payment the entity to convert; must not be {@code null}
     * @return the corresponding response DTO; never {@code null}
     */
    @Mapping(source = "order.id", target = "orderId")
    PaymentResponse toResponse(Payment payment);

    /**
     * Builds a new, not-yet-persisted {@link Payment} from the values already
     * resolved by the service.
     *
     * @param order               the order being paid; must not be {@code null}
     * @param amount              the payment amount in major units
     * @param status              the initial payment status (typically {@code PENDING})
     * @param reference           the unique payment reference
     * @param wompiTransactionId  the Wompi transaction id returned by the create call
     * @param redirectUrl         the async redirect URL, or {@code null} for synchronous methods
     * @return a new, not-yet-persisted {@link Payment} entity
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "paidAt", ignore = true)
    @Mapping(target = "paymentMethod", ignore = true)
    @Mapping(target = "order", source = "order")
    @Mapping(target = "amount", source = "amount")
    @Mapping(target = "status", source = "status")
    @Mapping(target = "reference", source = "reference")
    @Mapping(target = "wompiTransactionId", source = "wompiTransactionId")
    @Mapping(target = "redirectUrl", source = "redirectUrl")
    Payment toEntity(Order order,
                     BigDecimal amount,
                     PaymentStatus status,
                     String reference,
                     String wompiTransactionId,
                     String redirectUrl);

    /**
     * Copies the mutable fields from the webhook data onto an existing
     * {@link Payment} entity.
     *
     * <p>Only the {@code status}, {@code wompiTransactionId}, {@code paidAt},
     * and {@code paymentMethod} are updated. The rest of the fields (order,
     * amount, reference, redirectUrl, createdAt) are immutable after creation.
     * The entity must already be managed by the persistence context; MapStruct
     * does not persist it.</p>
     *
     * @param status             the new status from the webhook
     * @param wompiTransactionId the Wompi transaction id from the webhook
     * @param paidAt             the approval timestamp, or {@code null} if not approved
     * @param paymentMethod      the resolved payment method, or {@code null} if unknown
     * @param payment            the managed entity to update in place; must not be {@code null}
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "order", ignore = true)
    @Mapping(target = "amount", ignore = true)
    @Mapping(target = "reference", ignore = true)
    @Mapping(target = "redirectUrl", ignore = true)
    @Mapping(target = "status", source = "status")
    @Mapping(target = "wompiTransactionId", source = "wompiTransactionId")
    @Mapping(target = "paidAt", source = "paidAt")
    @Mapping(target = "paymentMethod", source = "paymentMethod")
    void updateEntity(PaymentStatus status,
                      String wompiTransactionId,
                      java.time.Instant paidAt,
                      com.artelier.api.integration.wompi.enums.PaymentMethod paymentMethod,
                      @MappingTarget Payment payment);
}