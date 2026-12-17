<a id="top"></a>

<!--suppress HtmlDeprecatedAttribute -->
<p align="center">
  <img src="docs/primary_logo.svg" alt="Artelier API" width="1920"/>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white" alt="Java 21"/>
  <img src="https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?logo=springboot&logoColor=white" alt="Spring Boot 4.2"/>
  <img src="https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white" alt="PostgreSQL 16"/>
  <img src="https://img.shields.io/badge/Redis-7-DC382D?logo=redis&logoColor=white" alt="Redis 7"/>
  <img src="https://img.shields.io/badge/Apache_Kafka-KRaft-231F20?logo=apachekafka&logoColor=white" alt="Kafka"/>
  <img src="https://img.shields.io/badge/Wompi-Payments-6C47FF" alt="Wompi"/>
  <img src="https://img.shields.io/badge/version-2.0.0-blue" alt="version 2.0.0"/>
  <img src="https://img.shields.io/github/last-commit/artelier-platform/artelier-api" alt="last commit"/>
  <img src="https://img.shields.io/badge/license-MIT-green" alt="license"/>
</p>

<p align="center">
  <img src="https://sonarcloud.io/api/project_badges/measure?project=artelier-platform_artelier-api&metric=alert_status" alt="Quality Gate"/>
  <img src="https://sonarcloud.io/api/project_badges/measure?project=artelier-platform_artelier-api&metric=coverage" alt="Coverage"/>
  <img src="https://sonarcloud.io/api/project_badges/measure?project=artelier-platform_artelier-api&metric=bugs" alt="Bugs"/>
  <img src="https://sonarcloud.io/api/project_badges/measure?project=artelier-platform_artelier-api&metric=vulnerabilities" alt="Vulnerabilities"/>
</p>

<p align="center">
  <b>REST API for Artelier Cajicá — an e-commerce platform for handmade ceramic and wood art.</b><br/>
  <i>API REST para Artelier Cajicá: la tienda en línea de arte hecho a mano.</i><br/><br/>
  <a href="https://artelier-web.vercel.app">🛍️ Storefront</a> ·
  <a href="https://p01--artelier-api--b9tkm5z79b2c.code.run">⚙️ Live API</a> ·
  <a href="https://p01--artelier-api--b9tkm5z79b2c.code.run/swagger">📚 Swagger UI</a> ·
  <a href="https://github.com/artelier-platform/artelier-web">🎨 Frontend repo</a> ·
  <a href="https://www.instagram.com/arteliercajica">📸 Instagram</a>
</p>

---

## Table of Contents

- [About the Project](#-about-the-project)
- [Features](#-features)
- [Tech Stack](#-tech-stack)
- [Architecture](#-architecture)
- [Key Flows](#-key-flows)
- [Security](#-security)
- [Getting Started](#-getting-started)
- [Environment Variables](#-environment-variables)
- [Testing & Quality](#-testing--quality)
- [CI/CD & Deployment](#-cicd--deployment)
- [Contributing](#-contributing)
- [License](#-license)
- [Author](#-author)

---

## 🎨 About the Project

**Artelier Cajicá** is a real handmade art brand based in Cajicá, Colombia. The brand sells
one-of-a-kind ceramic and wood sculptures — each piece hand-painted, some made entirely from
scratch with clay.

Until now, sales were mostly word-of-mouth and Instagram DMs
([@arteliercajica](https://www.instagram.com/arteliercajica)). This platform gives the artist a
dedicated online store that showcases her work properly, handles orders and payments, and builds
a real digital presence.

**What this API solves**

- Replaces DM-based ordering with a structured, trackable shopping flow
- Handles **mixed inventory**: in-stock pieces and made-to-order work (`UNLIMITED` / `AVAILABLE` stock types)
- Accepts Colombian payment methods — **card, Nequi and PSE** — through **Wompi**
- Gives the artist an **admin panel API** to manage products, categories, banners, orders, users and media
- Sends transactional email asynchronously, so a slow mail provider never blocks a request

**Why it is also a portfolio project**

It is built the way a production service would be: modular monolith by domain, stateless JWT auth
with rotating refresh tokens, Flyway migrations, Row Level Security, event-driven email through
Kafka, layered caching, rate limiting, a CI/CD pipeline with quality gates, and secrets handled
outside the repository.

---

## ✨ Features

| Area                | What it does                                                                                                         |
|---------------------|----------------------------------------------------------------------------------------------------------------------|
| 🛍️ **Catalog**      | Products with multiple images, categories, slug-based URLs, accent-insensitive search (`unaccent`), paginated listings |
| 📦 **Inventory**    | Per-product stock type for made-to-order (`UNLIMITED`) and one-of-a-kind pieces (`AVAILABLE`)                       |
| 🖼️ **Banners**      | Home-page banners with ordered items: insert at a position, move, activate/deactivate                                |
| 🧾 **Orders**       | Order creation, personal order history, admin listing with status filters and status updates                         |
| 💳 **Payments**     | Wompi card, Nequi and PSE; signed transactions; webhook with signature validation; PSE bank list                     |
| ⭐ **Reviews**       | Authenticated users create, edit and delete their product reviews                                                    |
| 👤 **Users**        | Profiles, multiple emails per account, primary email, email verification, ban / unban from the admin panel           |
| 🔐 **Auth**         | Short-lived JWT access tokens, opaque rotating refresh tokens, per-device sessions, reuse detection                  |
| ✉️ **Email**        | Verification emails through Brevo, produced and consumed over Kafka with a Dead Letter Topic                         |
| 🖼️ **Media**        | Image upload and validation, stored on Cloudinary                                                                    |
| 📊 **Stats**        | Dashboard statistics for the admin panel                                                                             |
| 📚 **Docs**         | OpenAPI / Swagger UI, [publicly available on the live deployment](https://p01--artelier-api--b9tkm5z79b2c.code.run/swagger) |

---

## 🧰 Tech Stack

| Layer | Technologies |
|-------|--------------|
| **Language** | <img src="https://img.shields.io/badge/Java_21-ED8B00?logo=openjdk&logoColor=white" alt="Java_21"/> |
| **Framework** | <img src="https://img.shields.io/badge/Spring_Boot_4.2-6DB33F?logo=springboot&logoColor=white" alt="Spring_Boot_4.2"/> <img src="https://img.shields.io/badge/Spring_Web_MVC-6DB33F?logo=spring&logoColor=white" alt="Spring_Web_MVC"/> <img src="https://img.shields.io/badge/Spring_Security-6DB33F?logo=springsecurity&logoColor=white" alt="Spring_Security"/> <img src="https://img.shields.io/badge/Spring_Cloud_OpenFeign-6DB33F?logo=spring&logoColor=white" alt="Spring_Cloud_OpenFeign"/> |
| **Persistence** | <img src="https://img.shields.io/badge/Spring_Data_JPA-Hibernate_7-59666C?logo=hibernate&logoColor=white" alt="Spring_Data_JPA-Hibernate_7"/> <img src="https://img.shields.io/badge/PostgreSQL_16-4169E1?logo=postgresql&logoColor=white" alt="PostgreSQL_16"/> <img src="https://img.shields.io/badge/Flyway-CC0200?logo=flyway&logoColor=white" alt="Flyway"/> |
| **Cache & Messaging** | <img src="https://img.shields.io/badge/Redis_7-DC382D?logo=redis&logoColor=white" alt="Redis_7"/> <img src="https://img.shields.io/badge/Valkey-Production-6983FF" alt="Valkey"/> <img src="https://img.shields.io/badge/Caffeine-In--memory-6DB33F?logo=spring&logoColor=white" alt="Caffeine-In--memory"/> <img src="https://img.shields.io/badge/Apache_Kafka-KRaft-231F20?logo=apachekafka&logoColor=white" alt="Apache_Kafka-KRaft"/> |
| **Security** | <img src="https://img.shields.io/badge/JWT-JJWT_0.12-000000?logo=jsonwebtokens&logoColor=white" alt="JWT-JJWT_0.12"/> <img src="https://img.shields.io/badge/Bucket4j-Rate_Limiting-1F6FEB" alt="Bucket4j-Rate_Limiting"/> |
| **Payments** | <img src="https://img.shields.io/badge/Wompi-CARD_·_PSE_·_NEQUI-6C47FF" alt="Wompi-CARD_·_PSE_·_NEQUI"/> |
| **Integrations** | <img src="https://img.shields.io/badge/Cloudinary-Media-3448C5?logo=cloudinary&logoColor=white" alt="Cloudinary-Media"/> <img src="https://img.shields.io/badge/Brevo-Transactional_Email-0B996E" alt="Brevo-Transactional_Email"/> |
| **Mapping & Boilerplate** | <img src="https://img.shields.io/badge/MapStruct_1.6-F78D1E" alt="MapStruct_1.6"/> <img src="https://img.shields.io/badge/Lombok-BC4521" alt="Lombok"/> |
| **Docs & Monitoring** | <img src="https://img.shields.io/badge/Swagger-OpenAPI_3-85EA2D?logo=swagger&logoColor=black" alt="Swagger-OpenAPI_3"/> <img src="https://img.shields.io/badge/Spring_Actuator-6DB33F?logo=springboot&logoColor=white" alt="Spring_Actuator"/> |
| **Testing** | <img src="https://img.shields.io/badge/JUnit_5-25A162?logo=junit5&logoColor=white" alt="JUnit_5"/> <img src="https://img.shields.io/badge/Mockito-78A641" alt="Mockito"/> <img src="https://img.shields.io/badge/Spring_MockMvc-6DB33F?logo=spring&logoColor=white" alt="Spring_MockMvc"/> <img src="https://img.shields.io/badge/H2-PostgreSQL_mode-1021FF" alt="H2-PostgreSQL_mode"/> |
| **Quality** | <img src="https://img.shields.io/badge/JaCoCo-Coverage-BF1E2E" alt="JaCoCo-Coverage"/> <img src="https://img.shields.io/badge/SonarCloud-F3702A?logo=sonarcloud&logoColor=white" alt="SonarCloud"/> |
| **DevOps** | <img src="https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white" alt="Docker"/> <img src="https://img.shields.io/badge/Docker_Compose-2496ED?logo=docker&logoColor=white" alt="Docker_Compose"/> <img src="https://img.shields.io/badge/GitHub_Actions-2088FF?logo=githubactions&logoColor=white" alt="GitHub_Actions"/> <img src="https://img.shields.io/badge/Maven_3.9-C71A36?logo=apachemaven&logoColor=white" alt="Maven_3.9"/> <img src="https://img.shields.io/badge/Infisical-Secrets-ECF230?logo=infisical&logoColor=black" alt="Infisical-Secrets"/> |
| **Hosting** | <img src="https://img.shields.io/badge/Northflank-01E23D" alt="Northflank"/> <img src="https://img.shields.io/badge/Aiven-FF3554?logo=aiven&logoColor=white" alt="Aiven"/> <img src="https://img.shields.io/badge/Vercel-000000?logo=vercel&logoColor=white" alt="Vercel"/> <img src="https://img.shields.io/badge/Cloudinary-3448C5?logo=cloudinary&logoColor=white" alt="Cloudinary"/> |

---

## 🏗 Architecture

<p align="center">
  <img src="docs/Diagrama_Arquitectura.svg" alt="Artelier API — Architecture diagram" width="100%"/>
</p>

The API is a **modular monolith organized by business domain**, not by technical layer. Every
business module is self-contained and repeats the same internal structure, which keeps the code
easy to navigate and leaves a clear path to split a module into a service if it ever needs to scale
independently.

### Module layout

<p align="center">
  <img src="docs/Diagrama_Componentes.svg" alt="Artelier API — Components diagram" width="100%"/>
</p>

**Business modules:** `auth`, `user`, `verification`, `catalog`, `banner`, `order`, `payment`,
`review`, `stats` and `admin`.

**Cross-cutting pieces:**

- **`shared`** — security, CORS, OpenAPI and typed `@ConfigurationProperties`; the global
  exception handler; JWT utilities; hashing; pagination sanitizing; the `AppResponse` envelope
- **`integration`** — external services behind interfaces: `cloudinary` (media), `mail` (Brevo through
  OpenFeign) and `wompi` (card, Nequi and PSE through OpenFeign, acceptance-token cache and
  webhook signature validation)
- **`messaging.kafka`** — asynchronous email verification: producer, consumer, event and Kafka
  configuration
- **Caching & rate limiting** — Caffeine for product listings and Wompi acceptance tokens, Redis
  for verification-resend limits, Bucket4j for login attempts

### Package structure

```
com.artelier.api
├── admin               # Admin endpoints (aggregates banner, catalog and user services)
├── auth                # Login, registration, sessions and JWT security
├── banner              # Home banners and their ordered items
├── catalog             # Products, product images and categories
├── order               # Orders and order items
├── payment             # Payments and the Wompi webhook
├── review              # Product reviews
├── stats               # Dashboard statistics
├── user                # Profiles and emails
├── verification        # Email verification tokens and rate limiting
├── integration         # External service integrations
│   ├── cloudinary
│   ├── mail
│   └── wompi
├── messaging           # Asynchronous messaging
│   └── kafka
│       └── email       # Producer, consumer, event and Kafka configuration
└── shared              # Cross-cutting code
    ├── config          # Security, CORS, OpenAPI and typed properties
    ├── dto
    ├── exception       # Global exception handling
    └── util            # JWT, hashing and helper utilities
```

Each business module follows the same layout:

```
<module>
├── controller          # REST endpoints
├── dto
│   ├── request         # API input contracts
│   └── response        # API output contracts
├── entity              # JPA domain models
├── exception           # Module-specific exceptions (handled by GlobalExceptionHandler)
├── mapper              # MapStruct entity ⇄ DTO transformations
├── repository          # Spring Data JPA
└── service
    └── impl            # Business logic
```

### Data model

Schema managed by **Flyway** (`V1`–`V8`), validated by Hibernate on startup (`ddl-auto=validate`).

<p align="center">
  <img src="docs/Diagrama_ER.svg" alt="Artelier API — Entity-relationship diagram" width="100%"/>
</p>

Migration `V8` enables the `unaccent` extension (accent-insensitive search) and turns on
**Row Level Security** for the user, catalog, order, payment and banner tables.

---

## 🔄 Key Flows

### Authentication with rotating refresh tokens

Access tokens are short-lived JWTs (15 minutes by default). Refresh tokens are opaque random
values: only their **hash** is stored, each use rotates them, and replaying an already-used token
is treated as a theft signal.

```mermaid
sequenceDiagram
  autonumber
  participant C as Client
  participant A as Artelier API
  participant D as PostgreSQL

  C->>A: POST /auth/login
  A->>A: Bucket4j login-attempt check
  A->>D: Validate credentials, create session (hashed refresh token)
  A-->>C: Access JWT (15 min) + refresh token (7 days)

  Note over C,A: Access token expires
  C->>A: POST /auth/refresh {refreshToken}
  A->>D: Look up session by token hash
  alt Token valid and unused
    A->>D: Rotate: revoke old, issue new refresh token
    A-->>C: New access JWT + new refresh token
  else Token already used (reuse detected)
    A->>D: Revoke the user's sessions
    A-->>C: 401 Unauthorized
  end

  C->>A: POST /auth/logout {refreshToken}
  A->>D: Revoke session (USER_LOGOUT)
```

### Payment with Wompi

```mermaid
sequenceDiagram
  autonumber
  participant C as Client
  participant A as Artelier API
  participant W as Wompi

  C->>A: POST /orders
  A-->>C: Order created (pending payment)
  C->>A: POST /payments/orders/{orderId} (CARD · NEQUI · PSE)
  A->>W: Fetch acceptance tokens (cached with Caffeine)
  A->>W: Create transaction with integrity signature
  A-->>C: Payment created (PENDING) + redirect data

  W-->>A: POST /payments/webhook (transaction.updated)
  A->>A: Validate event signature (events key)
  alt Signature invalid
    A-->>W: 401 Unauthorized
  else Valid
    A->>A: Confirm payment and update order status
    A-->>W: 200 OK
  end
  C->>A: GET /payments/orders/{orderId}
  A-->>C: Current payment status
```

Payment statuses: `PENDING`, `APPROVED`, `DECLINED`, `VOIDED`. Payment methods: `CARD`, `NEQUI`,
`PSE`.

### Email verification over Kafka

```mermaid
sequenceDiagram
  autonumber
  participant U as User
  participant A as Artelier API
  participant K as Kafka
  participant B as Brevo

  U->>A: Register / add email
  A->>K: Publish EmailVerificationRequested
  A-->>U: 2xx, account in PENDING_VERIFICATION
  K->>A: Consumer (group artelier-email-service)
  A->>B: Send template email with verification link
  Note over K,A: Failed messages are routed to a Dead Letter Topic
  U->>A: GET /user/emails/verify?token=...
  A-->>U: Email verified, account becomes ACTIVE
```

Sending a verification email is decoupled from the HTTP request: the request only publishes an
event, so provider latency or outages never block registration. Resend requests are rate-limited
with Redis.

---

## 🔒 Security

| Concern                  | Implementation                                                                                                                         |
|--------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| **Authentication**       | Stateless JWT (JJWT) with `key-id` and issuer claims; no server-side HTTP session                                                      |
| **Refresh tokens**       | Opaque, random, stored only as a hash; rotated on every use; reuse detection revokes sessions                                          |
| **Sessions**             | One session per device, revocable with a reason (`USER_LOGOUT`, `LOGOUT_ALL`, `PASSWORD_CHANGED`, `ACCOUNT_SUSPENDED`, `SESSION_EXPIRED`, `SECURITY_ACTION`) |
| **Authorization**        | Role-based (`ADMIN`, `BUYER`) with route-level rules plus `@PreAuthorize`; ownership checks in the service layer                       |
| **Unverified accounts**  | Users in `PENDING_VERIFICATION` can only reach `/user/emails/**`, `/auth/refresh` and `/auth/logout`                                   |
| **Brute force**          | Bucket4j rate limiting on login attempts; Redis-backed limits on verification emails                                                   |
| **Payments**             | Wompi integrity signature on outgoing transactions; webhook rejected with `401` unless the event signature validates                   |
| **Database**             | PostgreSQL Row Level Security enabled on core tables; TLS required in deployed environments                                            |
| **Uploads**              | File type validation and a 5 MB limit on multipart requests                                                                            |
| **CORS**                 | Explicit allow-list through `CORS_ALLOWED_ORIGINS`                                                                                     |
| **Secrets**              | Never committed. Managed with Infisical (or a local `.env` that is git-ignored)                                                        |
| **Containers**           | Multi-stage build, JRE-only runtime image, non-root user, infrastructure ports bound to `127.0.0.1`                                    |
| **Dependencies**         | Patched versions of Tomcat, PostgreSQL JDBC, Hibernate, lz4-java and snappy-java are pinned in the `pom.xml` until the Boot BOM catches up |
| **Production hardening** | Only `health` is exposed through Actuator in the production profile. Swagger UI is **intentionally left public** so the API can be explored as part of this portfolio; protected endpoints still require a valid JWT |

---

## 🚀 Getting Started

### Prerequisites

- **Java 21** and **Maven 3.9+**
- **Docker** and **Docker Compose**
- *(optional)* **Infisical CLI** for secrets management

### 1. Clone the repo

```bash
git clone https://github.com/artelier-platform/artelier-api.git
cd artelier-api
```

### 2. Configure the environment

Every variable is documented in [Environment Variables](#-environment-variables), with reference
files in `.env.example.dev` (development) and `.env.example.prod` (production). Pick one option:

**Option A — Infisical (recommended).** Create the variables from `.env.example.dev` in an
Infisical project (environment `dev`) and prefix every command below with
`infisical run --env=dev --`. No file with secrets stays on disk.

**Option B — local `.env` file.**

```bash
cp .env.example.dev .env
# Fill in your values
```

When running with Maven, the API loads `.env` on startup. The `api` service in
`docker-compose.yml` does **not** read it: it forwards variables from the environment of the
`docker compose` process, so start the full stack through Infisical (step 5) or export the
variables in your shell first.

### 3. Start the infrastructure

```bash
docker compose up -d db redis kafka
# with Infisical:
# infisical run --env=dev -- docker compose up -d db redis kafka
```

Starts **PostgreSQL 16**, **Redis 7** (AOF persistence) and a single-node **Kafka** broker (KRaft).
All three are published on `127.0.0.1` only, and have health checks. **Flyway** applies all
migrations when the app starts — no manual database setup.

### 4. Run the API

When the API runs on your machine (outside Docker), point it at the published ports:

```properties
DB_HOST=localhost
SPRING_DATA_REDIS_HOST=localhost
KAFKA_BOOTSTRAP_SERVERS=localhost:9094
# The default datasource URL enforces sslmode=require; the local container has no SSL, so override it:
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/artelier_dev
```

Then:

```bash
mvn spring-boot:run
# with Infisical:
# infisical run --env=dev -- mvn spring-boot:run
```

The API is available at `http://localhost:8080` and Swagger UI at `http://localhost:8080/swagger`.
The live documentation is at
[`/swagger` on the deployed API](https://p01--artelier-api--b9tkm5z79b2c.code.run/swagger).

### 5. Full local stack with Docker

```bash
infisical run --env=dev -- docker compose up -d --build
```

Builds the application image with the multi-stage `Dockerfile` and starts PostgreSQL, Redis, Kafka
and the API together. The `api` service overrides host and port values to use the internal service
names (`db:5432`, `redis:6379`, `kafka:9092`), whatever host ports you chose.

> **Docker image:** stage 1 (`maven:3.9-eclipse-temurin-21`) caches dependencies and packages the
> JAR; stage 2 (`eclipse-temurin:21-jre-jammy`) runs only the JRE as a **non-root** user.

---

## ⚙️ Environment Variables

The API is configured entirely through environment variables. The complete, commented list lives
in the repository, so it is not duplicated here:

| File | Purpose |
|------|---------|
| [`.env.example.dev`](.env.example.dev) | Local development reference (sandbox keys, Swagger on, verbose Actuator) |
| [`.env.example.prod`](.env.example.prod) | Production reference (Swagger on for the portfolio demo, only `health` exposed) |

### 🔑 Use Infisical

Secrets are managed with **[Infisical](https://infisical.com)**: nothing sensitive is stored on disk or
committed, and every environment (`dev`, `prod`) has its own set of values.

1. Create the variables from the example file in an Infisical project, one environment per file.
2. Run any command through the CLI so they are injected into the process:

```bash
infisical run --env=dev -- mvn spring-boot:run
infisical run --env=dev -- docker compose up -d --build
```

The repository already includes an `.infisical.yaml` that links it to the project. A local `.env`
file still works for quick experiments with Maven, but Infisical is the supported way to run the
full Docker stack, because `docker-compose.yml` forwards its variables from the environment of the
`docker compose` process instead of reading a file.

> Optional variables with defaults (for example `JWT_ACCESS_EXPIRATION_MINUTES`, `BREVO_BASE_URL`
> or `MAIL_VERIFICATION_PATH`) are defined in `src/main/resources/application.properties`.

### 📜 CA certificates (production)

PostgreSQL and Kafka verify TLS against Aiven's CA. The certificates are not committed or baked into
the image: they are mounted as Northflank **secret files**, and two variables point to them.

| Variable | Path in the container |
|----------|-----------------------|
| `DB_CA_CERT_PATH` | `/app/certs/db/ca.pem` |
| `KAFKA_CA_CERTIFICATE_PATH` | `/app/certs/kafka/ca.pem` |

---

## 🧪 Testing & Quality

The project has a broad automated suite covering controllers (contract, security and validation),
services, utilities, DTO validation and the external-service clients.

| Tool | Role |
|------|------|
| <img src="https://img.shields.io/badge/JUnit_5-25A162?logo=junit5&logoColor=white" alt="JUnit_5"/> | Test framework |
| <img src="https://img.shields.io/badge/Mockito-78A641" alt="Mockito"/> | Mocking collaborators |
| <img src="https://img.shields.io/badge/Spring_MockMvc-6DB33F?logo=spring&logoColor=white" alt="Spring_MockMvc"/> | HTTP-layer contract and security tests |
| <img src="https://img.shields.io/badge/Spring_Security_Test-6DB33F?logo=springsecurity&logoColor=white" alt="Spring_Security_Test"/> | Authenticated and role-based scenarios |
| <img src="https://img.shields.io/badge/H2-PostgreSQL_mode-1021FF" alt="H2-PostgreSQL_mode"/> | In-memory database; Flyway disabled, schema created from entities |
| <img src="https://img.shields.io/badge/JaCoCo-Coverage-BF1E2E" alt="JaCoCo-Coverage"/> | Coverage reports (XML + HTML) |
| <img src="https://img.shields.io/badge/SonarCloud-F3702A?logo=sonarcloud&logoColor=white" alt="SonarCloud"/> | Static analysis and quality gate |

Kafka, Brevo and Wompi are mocked in tests, so the suite needs no external services.

```bash
# Run all tests
mvn test

# Tests + coverage report
mvn verify
```

The JaCoCo report is generated at `target/site/jacoco/index.html`
(Windows: `start target\site\jacoco\index.html` · macOS: `open` · Linux: `xdg-open`).

DTOs, entities, mappers, configuration classes and the application entrypoint are excluded from
coverage and analysis so the metrics reflect real business logic.

---
## ☁️ CI/CD & Deployment

### Pipeline

- Runs on every push and pull request targeting `main` or `develop` (`mvn verify` + JaCoCo)
- SonarCloud only runs on pull requests and on `main` (its free plan does not store analysis for other branches)
- Every push to `main` is built from the `Dockerfile` and deployed by Northflank's own CI, independently of the GitHub Actions run; Vercel deploys the frontend
- Secrets live in **Infisical** and are synced to the Northflank secret group and the Vercel environment variables

### Current Deployment (free tier · $0 / month)

The project currently runs entirely on free plans. Every piece below was chosen to keep the
monthly cost at zero while still running the real architecture (PostgreSQL, Redis and Kafka),
not a simplified stand-in.

<p align="center">
  <img src="docs/Diagrama_Despliegue_Actual.svg" alt="Artelier API — Current deployment diagram (free tier)" width="100%"/>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Backend-Northflank-01E23D" alt="Northflank"/>
  <img src="https://img.shields.io/badge/Cache-Aiven_Valkey-FF3554?logo=aiven&logoColor=white" alt="Aiven Valkey"/>
  <img src="https://img.shields.io/badge/Database-Aiven_PostgreSQL-FF3554?logo=aiven&logoColor=white" alt="Aiven PostgreSQL"/>
  <img src="https://img.shields.io/badge/Kafka-Aiven-FF3554?logo=aiven&logoColor=white" alt="Aiven"/>
  <img src="https://img.shields.io/badge/Frontend-Vercel-black?logo=vercel&logoColor=white" alt="Vercel"/>
  <img src="https://img.shields.io/badge/Media-Cloudinary-3448C5?logo=cloudinary&logoColor=white" alt="Cloudinary"/>
</p>

| Component | Platform | Notes |
|-----------|----------|-------|
| **Frontend** | Vercel | Next.js (App Router) with a BFF layer; the browser never talks to the API directly ([artelier-web](https://github.com/artelier-platform/artelier-web)) |
| **API** | Northflank (Sandbox, Docker) | Spring Boot 4.2 · Java 21; one instance with 0.2 shared vCPU and 512 MB; Kafka producer **and** consumer run in the same service |
| **Redis** | Aiven for Valkey | Redis-compatible; verification-resend limits; TLS |
| **PostgreSQL** | Aiven for PostgreSQL | Flyway `V1`–`V8` on startup, RLS, TLS with CA verification |
| **Kafka** | Aiven | Verification topic + Dead Letter Topic, `SASL_SSL` (SCRAM-SHA-256) |
| **Media** | Cloudinary | The API uploads; browsers download straight from the CDN |
| **Email** | Brevo | Transactional email through OpenFeign |
| **Payments** | Wompi | CARD · NEQUI · PSE; results come back through `/payments/webhook` |
| **Secrets** | Infisical | Single source of truth, synced to Northflank and Vercel |

| Resource     | URL                                    |
|--------------|----------------------------------------|
| **API**      | https://p01--artelier-api--b9tkm5z79b2c.code.run |
| **Swagger UI** | https://p01--artelier-api--b9tkm5z79b2c.code.run/swagger |
| **Frontend** | https://artelier-web.vercel.app        |

> **Exploring the API:** open the Swagger UI above. Its "Servers" selector defaults to the same host
> that serves the page, so "Try it out" always hits the live API. Public endpoints (catalog, auth)
> work right away; for protected ones, log in through `POST /auth/login` and paste the access token
> with the **Authorize** button. The first load can take several seconds on the free tier (the
> OpenAPI document is generated on first request, and the instance has only 0.2 vCPU).

**Known limitations of the free tier**

- **Northflank Sandbox** gives the API 512 MB and 0.2 shared vCPU, with no autoscaling, high availability or SLA, so startup is slow
- **Aiven PostgreSQL** free plan: 1 GB of storage and at most 20 connections
- **Aiven** can power off free services that show no activity (PostgreSQL, Valkey and Kafka); they are powered back on from its console
- **Aiven** free Kafka keeps messages for 3 days, allows up to 5 topics with 2 partitions each and caps throughput at 250 KiB/s
- **Brevo** is capped at 300 emails per day

### Target Architecture (AWS)

The diagram below shows the **ideal AWS deployment** envisioned for a funded, production-grade
setup: one region, two availability zones, ECS on EC2 with Auto Scaling, and managed RDS,
ElastiCache and MSK in isolated data subnets.

<p align="center">
  <img src="docs/Diagrama_Despliegue_Aws_Ideal.svg" alt="Artelier API — Ideal AWS deployment diagram" width="100%"/>
</p>

| Concern | Free tier today | AWS target |
|---------|-----------------|------------|
| **Entry point** | Vercel domain | Route 53 → CloudFront (ACM TLS) + AWS WAF |
| **Compute** | Northflank + Vercel | ECS on EC2 with Auto Scaling, 2 AZ, behind public and internal ALBs |
| **PostgreSQL** | Aiven for PostgreSQL | RDS PostgreSQL 16, Multi-AZ with automatic backups |
| **Redis** | Aiven for Valkey | ElastiCache Redis |
| **Kafka** | Aiven | Amazon MSK across 2 AZ |
| **Media** | Cloudinary | S3 private bucket served through CloudFront (OAC) |
| **Secrets** | Infisical | AWS Secrets Manager, injected into tasks via IAM roles |
| **Observability** | Provider dashboards | CloudWatch logs, metrics and alarms (SNS) |
| **CI/CD** | GitHub Actions + Northflank CI | GitHub Actions → ECR → ECS (OIDC) |

**What the AWS design adds:** a security-group chain where each tier only accepts traffic from
the previous one (CloudFront → public ALB → frontend → internal ALB → API → RDS / Redis / MSK),
private subnets with outbound traffic only through NAT, one IAM role per task with no keys in
the code, and a public surface limited to `/payments/webhook` on the API.

**Pending in the code before migrating**

- Replace `CloudinaryService` with an S3 implementation (and the `cloudinary_id` / `*_public_id` columns)
- Add MSK authentication (TLS or IAM) in `KafkaConfig`
- Move Bucket4j and Caffeine state out of memory if more than one instance runs, since limits and caches are per instance today

---

## 🤝 Contributing

This is a personal portfolio project, but feedback and suggestions are welcome.

1. Fork the repo
2. Create a feature branch: `git checkout -b feat/my-feature`
3. Commit your changes: `git commit -m 'feat: add my feature'`
4. Push and open a Pull Request

Please follow [Conventional Commits](https://www.conventionalcommits.org/) and keep the tests green
(`mvn verify`) before opening a PR.

---

## 📃 License

Distributed under the MIT License. See `LICENSE` for details.

---

## 👨‍💻 Author

<p align="center">
  <img
    src="https://avatars.githubusercontent.com/MimiRandomDev"
    width="120"
    alt="MimiRandomDev GitHub avatar"
    style="border-radius:50%"
  />
</p>

<p align="center">
  <b>Geronimo Martinez Nuñez</b><br/>
  Systems Engineer · Full Stack Developer
</p>

I build backend systems and real-world applications that solve practical problems. Artelier
reflects that approach: clean, maintainable APIs with sound architecture, security and integration
of external services — for a real client.

- GitHub: [@MimiRandomDev](https://github.com/MimiRandomDev)

---

<p align="center">
  Built with ❤️ for <a href="https://www.instagram.com/arteliercajica">Artelier Cajicá</a> — handmade art from Cajicá, Colombia.
</p>

<p align="center"><a href="#top">⬆ Back to top</a></p>