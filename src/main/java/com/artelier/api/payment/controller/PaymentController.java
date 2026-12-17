package com.artelier.api.payment.controller;

import com.artelier.api.auth.security.UserPrincipal;
import com.artelier.api.integration.wompi.dto.response.WompiFinancialInstitutionsResponse;
import com.artelier.api.integration.wompi.service.WompiSignatureValidator;
import com.artelier.api.payment.dto.request.PaymentRequest;
import com.artelier.api.payment.dto.request.PaymentWebhookRequest;
import com.artelier.api.payment.dto.response.PaymentResponse;
import com.artelier.api.payment.service.PaymentService;
import com.artelier.api.shared.dto.AppResponse;
import com.artelier.api.shared.dto.swagger.SwaggerResponses;
import com.artelier.api.shared.security.PrincipalUtils;
import com.artelier.api.shared.swagger.SwaggerExamples;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/payments")
@RequiredArgsConstructor
@Tag(
        name = "Payments",
        description = """
                Payment lifecycle integrated with Wompi.
                ## Flow
                1. `POST /payments/orders/{orderId}` → pending payment + `reference`
                2. Open the Wompi Checkout Widget with the `reference`
                3. Customer completes payment
                4. Wompi notifies `POST /payments/webhook`
                5. Poll `GET /payments/orders/{orderId}` until a final status
                ## Methods
                | Method | Description |
                |--------|-------------|
                | `CARD` | Credit/debit card via Wompi widget |
                | `PSE` | Bank transfer — redirect to `redirectUrl` |
                | `NEQUI` | Mobile wallet push notification |
                ## Statuses
                | Status | Final | Description |
                |--------|-------|-------------|
                | `PENDING` | No | Created, not yet completed |
                | `APPROVED` | Yes | Confirmed |
                | `DECLINED` | Yes | Rejected by Wompi or the bank |
                | `VOIDED` | Yes | Reversed or cancelled |
                | `ERROR` | Yes | Unexpected processing error |
                ## Auth
                | Endpoint | Access |
                |----------|--------|
                | `POST /payments/webhook` | **Public** — Wompi signature validation |
                | All others | Bearer token required |
                """
)
public class PaymentController {

    private static final String WOMPI_TRANSACTION_UPDATED_EVENT = "transaction.updated";
    private static final String HEADER_X_FORWARDED_FOR = "X-Forwarded-For";

    private final PaymentService paymentService;
    private final WompiSignatureValidator signatureValidator;

    @PostMapping("/webhook")
    @SecurityRequirements
    @Operation(
            operationId = "receiveWompiWebhook",
            summary = "Receive Wompi webhook event",
            description = """
                    Public endpoint called by Wompi to notify transaction updates.
                    Secured by SHA-256 signature, not JWT.
                    1. Invalid signature → `401`.
                    2. Only `transaction.updated` events are processed; others are
                       acknowledged with `200` and ignored (so Wompi stops retrying).
                    3. For `transaction.updated`, the payment status is updated.
                    Response has no body. To know the payment result, poll
                    `GET /payments/orders/{orderId}`.
                    """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Event payload sent by Wompi",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = PaymentWebhookRequest.class)))
    )
    @ApiResponse(responseCode = "200", description = "Event received and processed (or ignored)")
    @ApiResponse(responseCode = "400", description = "Malformed webhook payload")
    @ApiResponse(responseCode = "401", description = "Invalid Wompi signature")
    public ResponseEntity<Void> handleWebhook(@RequestBody PaymentWebhookRequest request) {
        if (!signatureValidator.isValid(request)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        if (!WOMPI_TRANSACTION_UPDATED_EVENT.equals(request.event())) {
            return ResponseEntity.ok().build();
        }
        paymentService.confirmPayment(request);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/orders/{orderId}")
    @Operation(
            operationId = "createPayment",
            summary = "Create pending payment for an order",
            description = """
                    Creates a pending payment for the order. Call **before** opening the
                    Wompi Checkout Widget; the returned `reference` correlates the transaction.
                    For PSE the response includes `redirectUrl`; for `CARD` and `NEQUI` it is absent.
                    Next: open the widget with `reference`, then poll
                    `GET /payments/orders/{orderId}` until a final status.
                    """,
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
                    description = "Payment method and method-specific data",
                    required = true,
                    content = @Content(
                            mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = PaymentRequest.class)))
    )
    @ApiResponse(responseCode = "201", description = "Pending payment created — ready for Wompi Checkout",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.PaymentResponseBody.class),
                    examples = {
                            @ExampleObject(name = "card-or-nequi",
                                    value = SwaggerExamples.PAYMENT_CREATED_CARD_OR_NEQUI),
                            @ExampleObject(name = "pse",
                                    value = SwaggerExamples.PAYMENT_CREATED_PSE)
                    }))
    public ResponseEntity<AppResponse<PaymentResponse>> createPayment(
            @PathVariable UUID orderId,
            @Valid @RequestBody PaymentRequest request,
            HttpServletRequest httpRequest,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        PrincipalUtils.requireUserId(principal);
        String clientIp = extractClientIp(httpRequest);
        PaymentResponse payment = paymentService.createPendingPayment(
                orderId, request, clientIp, principal.getUser());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(AppResponse.success("Payment created successfully", payment));
    }

    @GetMapping("/orders/{orderId}")
    @Operation(
            operationId = "getPaymentByOrder",
            summary = "Get payment status by order",
            description = """
                    Current payment record for the order.
                    ## Polling
                    Poll every **3 seconds** with a max timeout of **5 minutes** until a
                    final status: `APPROVED`, `DECLINED`, `ERROR` or `VOIDED`.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Payment record found",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.PaymentResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.PAYMENT_APPROVED)))
    @ApiResponse(responseCode = "404", description = "Payment not found for order",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AppResponse.class),
                    examples = @ExampleObject(value = SwaggerExamples.PAYMENT_NOT_FOUND)))
    public ResponseEntity<AppResponse<PaymentResponse>> getPaymentByOrder(
            @PathVariable UUID orderId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        PrincipalUtils.requireUserId(principal);
        return ResponseEntity.ok(AppResponse.success(
                "Payment retrieved successfully",
                paymentService.findByOrderId(orderId, principal.getUser())
        ));
    }

    @GetMapping("/financial-institutions")
    @Operation(
            operationId = "getFinancialInstitutions",
            summary = "List available PSE financial institutions",
            description = """
                    Financial institutions supported by Wompi for PSE. Call before
                    rendering the PSE form to populate the bank selector.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Financial institutions retrieved",
            content = @Content(
                    mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = SwaggerResponses.FinancialInstitutionsResponseBody.class),
                    examples = @ExampleObject(value = SwaggerExamples.FINANCIAL_INSTITUTIONS)))
    @ApiResponse(responseCode = "500", description = "Unable to retrieve financial institutions — Wompi error")
    public ResponseEntity<AppResponse<List<WompiFinancialInstitutionsResponse>>> getFinancialInstitutions() {
        return ResponseEntity.ok(AppResponse.success(
                "Financial institutions retrieved successfully",
                paymentService.getFinancialInstitutions()
        ));
    }

    private String extractClientIp(HttpServletRequest request) {
        String forwarded = request.getHeader(HEADER_X_FORWARDED_FOR);
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}