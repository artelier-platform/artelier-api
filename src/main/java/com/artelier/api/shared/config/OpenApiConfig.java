package com.artelier.api.shared.config;

import io.swagger.v3.oas.annotations.ExternalDocumentation;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.info.License;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import io.swagger.v3.oas.annotations.servers.Server;
import org.springframework.context.annotation.Configuration;

/**
 * Global OpenAPI configuration for the Artelier API.
 *
 * <p>This class holds no logic: it only carries the annotations that
 * springdoc turns into the top-level sections of the generated OpenAPI
 * document.</p>
 *
 * <ul>
 *   <li>{@link OpenAPIDefinition}: API metadata ({@code info}), the list of
 *       {@code servers}, the default {@code security} requirement and the
 *       external documentation link.</li>
 *   <li>{@link SecurityScheme}: definition of the {@code bearerAuth} scheme
 *       (JWT sent in the {@code Authorization} header).</li>
 * </ul>
 *
 * <h2>Security model</h2>
 * <p>The {@code bearerAuth} requirement is applied <b>globally</b>, so every
 * operation is documented as protected by default. Public endpoints opt out
 * individually with
 * {@link io.swagger.v3.oas.annotations.security.SecurityRequirements}
 * (an empty requirement list) on the controller method. This includes the
 * authentication endpoints themselves (register, login, refresh, logout) and
 * the Wompi webhook, which is instead authenticated by its own SHA-256 event
 * signature.</p>
 *
 * <h2>Servers</h2>
 * <p>The first entry is the <b>relative URL {@code /}</b>: Swagger UI resolves it
 * against the address the page was opened from, so "Try it out" always targets
 * the same host that serves the documentation (Northflank, localhost, or any
 * future host) and never fails because of a stale hardcoded URL. The other
 * entries are explicit shortcuts, useful when the UI is opened from a
 * different origin (for example a local Swagger pointing at production).</p>
 *
 * <p>For URLs generated correctly behind the Northflank proxy, set
 * {@code server.forward-headers-strategy=framework} in the application
 * properties.</p>
 *
 * <h2>Related classes</h2>
 * <ul>
 *   <li>{@link com.artelier.api.shared.dto.AppResponse} — the envelope that
 *       wraps every JSON response.</li>
 *   <li>{@link com.artelier.api.shared.dto.swagger.SwaggerResponses} — concrete
 *       {@code AppResponse<T>} subtypes used to anchor SpringDoc schemas to
 *       specific payload types.</li>
 * </ul>
 *
 * @see com.artelier.api.shared.dto.AppResponse
 * @see com.artelier.api.shared.dto.swagger.SwaggerResponses
 */
@Configuration
@OpenAPIDefinition(

        info = @Info(
                title = "Artelier API",
                version = "1.0.0",
                description = """
                        REST backend for **Artelier**, an e-commerce platform for handmade \
                        and artisanal products.

                        ## Links

                        | Resource | URL |
                        |----------|-----|
                        | **Frontend** | https://artelier-web.vercel.app/ |
                        | **API repository** | https://github.com/artelier-platform/artelier-api |

                        ## MVP Scope

                        This release covers the complete backend feature set:

                        | Module | Description |
                        |--------|-------------|
                        | **Authentication** | JWT-based login, registration, token refresh, and logout with refresh-token rotation |
                        | **Authorization** | Role-based access control — `ADMIN` and `BUYER` roles |
                        | **User Moderation** | Admin ban / unban operations |
                        | **User Emails** | Up to 3 emails per account, with email verification delivered asynchronously through Kafka |
                        | **Product Catalog** | Full CRUD with category filtering, slug generation, soft delete, and visibility toggle |
                        | **Image Management** | Cloudinary upload and deletion, coordinated by index with per-image metadata |
                        | **Categories** | Public listing and admin creation with unique slug enforcement |
                        | **Banners** | Public listing of the active storefront banners |
                        | **Reviews** | Product reviews tied to purchased order items |
                        | **Order Management** | Order creation with stock validation, role-scoped listing, status transitions, and pagination |
                        | **Payments** | Wompi gateway integration — CARD, PSE, and NEQUI; webhook processing with SHA-256 signature validation |
                        | **Admin Statistics** | Dashboard metrics: monthly sales, pending orders, active products, and top-selling product |
                        | **CI/CD** | Automated pipeline with SonarCloud quality gate and deployment to Northflank |

                        ## Authentication

                        Protected endpoints require a Bearer JWT token in the `Authorization` header.

                        The following endpoints are **public** and do not require a token:

                        - Authentication: `POST /auth/register`, `POST /auth/login`,
                          `POST /auth/refresh` and `POST /auth/logout`
                        - Public catalog reads: products, categories and banners
                        - `GET /user/emails/verify`, which receives the token from the email link
                        - `POST /payments/webhook`, which is secured via Wompi SHA-256
                          event signature validation instead of JWT

                        Everything else requires a valid access token. Admin endpoints additionally
                        require the `ADMIN` role.

                        ## Response Format

                        Every JSON response is wrapped in the same envelope:

                        | Field | Description |
                        |-------|-------------|
                        | `success` | `true` when the request was processed correctly |
                        | `message` | Human-readable summary of the result |
                        | `data` | Payload of the response (when applicable) |

                        Errors use the same envelope with `success = false`.

                        ## Stock Types

                        | Type | Behavior |
                        |------|----------|
                        | `UNLIMITED` | No stock tracking |
                        | `AVAILABLE` | Stock tracked and decremented on order |
                        | `MADE_TO_ORDER` | Stock tracked; items produced on demand |

                        ## Order Status Flow

                        | Transition | Triggered by | Who |
                        |------------|--------------|-----|
                        | → `PENDING_PAYMENT` | Order created | Buyer |
                        | `PENDING_PAYMENT` → `PROCESSING` | Payment initiated | System |
                        | `PROCESSING` → `PAID` | Payment approved | System |
                        | `PROCESSING` → `PENDING_PAYMENT` | Payment declined or voided | System |
                        | `PAID` → `SHIPPED` | Manual status update | Admin only |
                        | `PENDING_PAYMENT` → `CANCELLED` | Manual status update | Buyer only (own order) |
                        """,

                contact = @Contact(
                        name = "Geronimo Martinez Nuñez",
                        url = "https://github.com/MimiRandomDev"
                ),

                license = @License(
                        name = "MIT License",
                        url = "https://opensource.org/licenses/MIT"
                )
        ),

        servers = {
                @Server(
                        description = "Current server (same host that serves this page)",
                        url = "/"
                ),
                @Server(
                        description = "Production (Northflank)",
                        url = "https://p01--artelier-api--b9tkm5z79b2c.code.run"
                ),
                @Server(
                        description = "Local Development",
                        url = "http://localhost:8080"
                )
        },

        security = {
                @SecurityRequirement(name = "bearerAuth")
        },

        externalDocs = @ExternalDocumentation(
                description = "Project repository",
                url = "https://github.com/artelier-platform/artelier-api"
        )
)
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT",
        in = SecuritySchemeIn.HEADER,
        description = """
                JWT Authorization using Bearer token.

                **Format:**
                `Authorization: Bearer <token>`

                **Example:**
                `Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9...`

                Obtain a token via `POST /auth/login`.
                """
)
public class OpenApiConfig {
}