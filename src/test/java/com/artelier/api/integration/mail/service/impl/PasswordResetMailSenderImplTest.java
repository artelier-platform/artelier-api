package com.artelier.api.integration.mail.service.impl;

import com.artelier.api.integration.mail.dto.request.SendSmtpEmail;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailSender;
import com.artelier.api.integration.mail.dto.request.SendSmtpEmailTo;
import com.artelier.api.integration.mail.dto.response.CreateSmtpEmail;
import com.artelier.api.integration.mail.exception.EmailDeliveryException;
import com.artelier.api.integration.mail.service.BrevoService;
import com.artelier.api.shared.config.properties.AppProperties;
import com.artelier.api.shared.config.properties.BrevoProperties;
import com.artelier.api.user.entity.User;
import com.artelier.api.user.entity.UserEmail;
import com.artelier.api.user.exception.UserEmailNotFoundException;
import com.artelier.api.user.repository.UserEmailRepository;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("PasswordResetMailSenderImpl — BRUTAL")
class PasswordResetMailSenderImplTest {

    private static final String TO = "victim@example.com";
    private static final String TOKEN = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1c2VyIn0.sig";
    private static final String USERNAME = "victim01";
    private static final String FRONTEND_URL = "https://app.artelier.com";
    private static final String RESET_PATH = "/auth/reset-password";
    private static final String SENDER_NAME = "Artelier";
    private static final String SENDER_EMAIL = "no-reply@artelier.com";
    private static final long TEMPLATE_ID = 42L;

    @Mock private BrevoService brevoService;
    @Mock private UserEmailRepository userEmailRepository;

    private AppProperties appProperties;
    private BrevoProperties brevoProperties;
    private PasswordResetMailSenderImpl sender;

    @BeforeEach
    void setUp() {
        appProperties = new AppProperties();
        AppProperties.Mail mail = new AppProperties.Mail();
        mail.setFrontendUrl(FRONTEND_URL);
        mail.setPasswordResetPath(RESET_PATH);
        appProperties.setMail(mail);

        brevoProperties = new BrevoProperties();
        BrevoProperties.Sender senderCfg = new BrevoProperties.Sender();
        senderCfg.setName(SENDER_NAME);
        senderCfg.setEmail(SENDER_EMAIL);
        brevoProperties.setSender(senderCfg);
        BrevoProperties.Templates templates = new BrevoProperties.Templates();
        templates.setAuthPasswordReset(TEMPLATE_ID);
        brevoProperties.setTemplates(templates);

        sender = new PasswordResetMailSenderImpl(
                brevoService, userEmailRepository, appProperties, brevoProperties);
    }

    // =========================================================
    // Helpers
    // =========================================================

    private static UserEmail userEmailOf(String username) {
        User user = User.builder()
                .id(UUID.randomUUID())
                .username(username)
                .build();
        return UserEmail.builder()
                .id(UUID.randomUUID())
                .user(user)
                .email(TO)
                .verified(true)
                .primary(true)
                .build();
    }

    /** CreateSmtpEmail es un record con DOS componentes: messageId y messageIds. */
    private static CreateSmtpEmail okResponse(String messageId) {
        return new CreateSmtpEmail(messageId, List.of(messageId));
    }

    private static FeignException feignException(int status) {
        Request request = Request.create(
                Request.HttpMethod.POST,
                "https://api.brevo.com/v3/smtp/email",
                Collections.emptyMap(),
                null,
                StandardCharsets.UTF_8,
                null);
        Response response = Response.builder()
                .status(status)
                .reason("Error")
                .request(request)
                .headers(Collections.emptyMap())
                .body("{\"message\":\"fail\"}", StandardCharsets.UTF_8)
                .build();
        return FeignException.errorStatus("sendTransacEmail", response);
    }

    // =========================================================
    // Happy path (baseline)
    // =========================================================

    @Nested
    @DisplayName("happy path")
    class HappyPath {

        @Test
        @DisplayName("construye el email con sender, recipient, templateId y params correctos")
        void buildsEmailCorrectly() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any(SendSmtpEmail.class)))
                    .thenReturn(okResponse("msg-id-123"));

            CreateSmtpEmail result = sender.sendPasswordReset(TO, TOKEN);

            assertThat(result.messageId()).isEqualTo("msg-id-123");

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            SendSmtpEmail email = captor.getValue();

            // Sender
            assertThat(email.sender().name()).isEqualTo(SENDER_NAME);
            assertThat(email.sender().email()).isEqualTo(SENDER_EMAIL);

            // Recipient
            assertThat(email.to()).hasSize(1);
            SendSmtpEmailTo to = email.to().getFirst();
            assertThat(to.email()).isEqualTo(TO);
            assertThat(to.name()).isEqualTo(USERNAME);

            // Template
            assertThat(email.templateId()).isEqualTo(TEMPLATE_ID);

            // Params
            assertThat(email.params())
                    .containsEntry("USER_NAME", USERNAME)
                    .containsEntry("PASSWORD_RESET_LINK",
                            FRONTEND_URL + RESET_PATH + "?token=" + TOKEN);
        }
    }

    // =========================================================
    // Resolución del destinatario
    // =========================================================

    @Nested
    @DisplayName("resolución del destinatario — BRUTAL")
    class RecipientResolution {

        @Test
        @DisplayName("email inexistente → UserEmailNotFoundException con la dirección en el mensaje")
        void unknownEmailThrows() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(UserEmailNotFoundException.class)
                    .hasMessageContaining(TO);

            verifyNoInteractions(brevoService);
        }

        @Test
        @DisplayName("email inexistente: NO debe llamar a Brevo (falla temprano)")
        void unknownEmailDoesNotCallBrevo() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.empty());

            try {
                sender.sendPasswordReset(TO, TOKEN);
            } catch (UserEmailNotFoundException ignored) {
            }

            verify(brevoService, never()).sendTransacEmail(any());
        }

        @Test
        @DisplayName("búsqueda usa el email EXACTO recibido (no normaliza a lowercase)")
        void lookupUsesExactEmail() {
            String mixedCase = "Victim@Example.COM";
            when(userEmailRepository.findByEmail(mixedCase)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> sender.sendPasswordReset(mixedCase, TOKEN))
                    .isInstanceOf(UserEmailNotFoundException.class);

            verify(userEmailRepository).findByEmail(mixedCase);
        }

        @Test
        @DisplayName("email null → el repositorio recibe null y falla con UserEmailNotFoundException")
        void nullEmailBehavior() {
            when(userEmailRepository.findByEmail(null)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> sender.sendPasswordReset(null, TOKEN))
                    .isInstanceOf(UserEmailNotFoundException.class);

            verify(userEmailRepository).findByEmail(null);
        }

        @Test
        @DisplayName("email vacío '' → se busca en repositorio, falla con UserEmailNotFoundException")
        void emptyEmailThrows() {
            when(userEmailRepository.findByEmail("")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> sender.sendPasswordReset("", TOKEN))
                    .isInstanceOf(UserEmailNotFoundException.class);
        }

        @Test
        @DisplayName("username del usuario se usa como nombre del destinatario (no el email)")
        void usernameUsedAsRecipientName() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf("cooluser")));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().to().getFirst().name()).isEqualTo("cooluser");
        }

        @Test
        @DisplayName("email del destinatario en 'to' es el parámetro recibido, no el del UserEmail")
        void recipientEmailIsParameterNotEntity() {
            // Aunque el UserEmail tenga un email, el 'to' debe ser el parámetro
            UserEmail ue = userEmailOf(USERNAME);
            ue.setEmail("different@example.com");
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(ue));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().to().getFirst().email()).isEqualTo(TO);
        }
    }

    // =========================================================
    // Construcción del link — ataques de inyección
    // =========================================================

    @Nested
    @DisplayName("construcción del link — BRUTAL")
    class LinkConstruction {

        @Test
        @DisplayName("token con caracteres especiales se concatena tal cual (sin URL-encode)")
        void tokenWithSpecialCharsConcatenatedRaw() {
            String weirdToken = "abc+def/ghi=jkl&mno#pqr";
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, weirdToken);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            // BUG POTENCIAL: el token se concatena sin URL-encode.
            // Un token con '&' o '#' rompería la query string.
            assertThat(link).contains(weirdToken);
            assertThat(link).isEqualTo(FRONTEND_URL + RESET_PATH + "?token=" + weirdToken);
        }

        @Test
        @DisplayName("token null → link con 'token=null' (BUG: no valida)")
        void nullTokenProducesLiteralNull() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, null);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            // El string "null" se concatena literalmente → link inválido enviado al usuario
            assertThat(link).endsWith("?token=null");
        }

        @Test
        @DisplayName("token vacío '' → link con 'token=' (link roto enviado al usuario)")
        void emptyTokenProducesBrokenLink() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, "");

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            assertThat(link).endsWith("?token=");
        }

        @Test
        @DisplayName("token con '?' adicional → link con doble query (documentar)")
        void tokenWithQuestionMark() {
            String tokenWithQuery = "abc?evil=1";
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, tokenWithQuery);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            // El link queda con dos '?' → query string malformado
            assertThat(link).contains("?token=abc?evil=1");
        }

        @Test
        @DisplayName("token con '#' (fragment) → el fragmento se pierde en el servidor (BUG)")
        void tokenWithFragment() {
            String tokenWithHash = "abc#fragment";
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, tokenWithHash);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            // '#' inicia fragmento: el servidor nunca verá "token=abc", solo "token="
            assertThat(link).contains("#fragment");
        }

        @Test
        @DisplayName("frontendUrl con trailing slash + path con leading slash → doble slash en URL")
        void doubleSlashWhenBothHaveSlashes() {
            appProperties.getMail().setFrontendUrl("https://app.artelier.com/");
            appProperties.getMail().setPasswordResetPath("/auth/reset-password");
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            // BUG POTENCIAL: "https://app.artelier.com//auth/reset-password?token=..."
            assertThat(link).contains("//auth");
        }

        @Test
        @DisplayName("frontendUrl sin scheme → link relativo inválido")
        void frontendUrlWithoutScheme() {
            appProperties.getMail().setFrontendUrl("app.artelier.com");
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            // Sin scheme, el email client no podrá hacer clic
            assertThat(link).startsWith("app.artelier.com");
            assertThat(link).doesNotContain("https://");
        }

        @Test
        @DisplayName("frontendUrl null → link 'null/auth/reset...' (BUG: no valida config)")
        void nullFrontendUrlProducesNullString() {
            appProperties.getMail().setFrontendUrl(null);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            assertThat(link).startsWith("null");
        }

        @Test
        @DisplayName("passwordResetPath null → link 'https://...null?token=' (BUG)")
        void nullResetPathProducesNullString() {
            appProperties.getMail().setPasswordResetPath(null);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            assertThat(link).contains("null");
        }

        @Test
        @DisplayName("frontendUrl con espacios → link con espacios (email client lo rompe)")
        void frontendUrlWithSpaces() {
            appProperties.getMail().setFrontendUrl("https://app.artelier.com ");
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String link = (String) captor.getValue().params().get("PASSWORD_RESET_LINK");

            assertThat(link).contains(" ");
        }
    }

    // =========================================================
    // Manejo de errores de Brevo
    // =========================================================

    @Nested
    @DisplayName("errores de Brevo — BRUTAL")
    class BrevoErrors {

        @Test
        @DisplayName("FeignException 500 → EmailDeliveryException")
        void feign500Wrapped() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenThrow(feignException(500));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(EmailDeliveryException.class);
        }

        @Test
        @DisplayName("FeignException 400 (bad request) → EmailDeliveryException")
        void feign400Wrapped() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenThrow(feignException(400));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(EmailDeliveryException.class);
        }

        @Test
        @DisplayName("FeignException 401 (API key inválida) → EmailDeliveryException")
        void feign401Wrapped() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenThrow(feignException(401));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(EmailDeliveryException.class);
        }

        @Test
        @DisplayName("FeignException 429 (rate limit) → EmailDeliveryException")
        void feign429Wrapped() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenThrow(feignException(429));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(EmailDeliveryException.class);
        }

        @Test
        @DisplayName("RuntimeException genérica de Brevo → se propaga SIN envolver (BUG: solo FeignException se envuelve)")
        void genericRuntimeExceptionPropagatesUnwrapped() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any()))
                    .thenThrow(new RuntimeException("connection reset"));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessage("connection reset")
                    .isNotInstanceOf(EmailDeliveryException.class);
        }

        @Test
        @DisplayName("NullPointerException de Brevo → se propaga SIN envolver")
        void npePropagatesUnwrapped() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenThrow(new NullPointerException("boom"));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(NullPointerException.class)
                    .isNotInstanceOf(EmailDeliveryException.class);
        }

        @Test
        @DisplayName("FeignException: la causa original se preserva en EmailDeliveryException")
        void feignCausePreserved() {
            FeignException feign = feignException(503);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenThrow(feign);

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(EmailDeliveryException.class)
                    .hasCause(feign);
        }
    }

    // =========================================================
    // Configuración de Brevo
    // =========================================================

    @Nested
    @DisplayName("configuración de Brevo — BRUTAL")
    class BrevoConfig {

        @Test
        @DisplayName("sender email null → se pasa null a SendSmtpEmailSender (Brevo rechazará)")
        void nullSenderEmail() {
            brevoProperties.getSender().setEmail(null);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().sender().email()).isNull();
        }

        @Test
        @DisplayName("sender name null → se pasa null (Brevo usará default o rechazará)")
        void nullSenderName() {
            brevoProperties.getSender().setName(null);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().sender().name()).isNull();
        }

        @Test
        @DisplayName("templateId = 0 (default si no se configura) → se envía 0 a Brevo")
        void defaultTemplateIdZero() {
            brevoProperties.getTemplates().setAuthPasswordReset(0L);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().templateId()).isEqualTo(0L);
        }

        @Test
        @DisplayName("templateId negativo → se pasa tal cual (Brevo rechazará)")
        void negativeTemplateId() {
            brevoProperties.getTemplates().setAuthPasswordReset(-1L);
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().templateId()).isEqualTo(-1L);
        }
    }

    // =========================================================
    // Estructura del email enviado
    // =========================================================

    @Nested
    @DisplayName("estructura del email — BRUTAL")
    class EmailStructure {

        @Test
        @DisplayName("exactamente UN destinatario (no se filtra a otros)")
        void exactlyOneRecipient() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            assertThat(captor.getValue().to()).hasSize(1);
        }

        @Test
        @DisplayName("params contiene EXACTAMENTE las dos claves esperadas (no más, no menos)")
        void paramsHaveExactKeys() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            Map<String, Object> params = captor.getValue().params();

            assertThat(params).hasSize(2);
            assertThat(params.keySet()).containsExactlyInAnyOrder("USER_NAME", "PASSWORD_RESET_LINK");
        }

        @Test
        @DisplayName("params NO contiene el token en claro fuera del link (no leak)")
        void tokenNotLeakedOutsideLink() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            Map<String, Object> params = captor.getValue().params();

            assertThat(params.get("USER_NAME")).isEqualTo(USERNAME);
            assertThat((String) params.get("PASSWORD_RESET_LINK")).contains(TOKEN);
        }

        @Test
        @DisplayName("el email NO incluye passwordHash ni datos sensibles del User")
        void noSensitiveDataInEmail() {
            User user = User.builder()
                    .id(UUID.randomUUID())
                    .username(USERNAME)
                    .passwordHash("SUPER-SECRET-HASH")
                    .build();
            UserEmail ue = UserEmail.builder()
                    .id(UUID.randomUUID()).user(user).email(TO).build();
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(ue));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            String serialized = captor.getValue().toString();

            assertThat(serialized).doesNotContain("SUPER-SECRET-HASH");
        }

        @Test
        @DisplayName("sender se construye con los valores de BrevoProperties (no hardcoded)")
        void senderComesFromProperties() {
            brevoProperties.getSender().setName("CustomName");
            brevoProperties.getSender().setEmail("custom@artelier.com");
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService).sendTransacEmail(captor.capture());
            SendSmtpEmailSender s = captor.getValue().sender();
            assertThat(s.name()).isEqualTo("CustomName");
            assertThat(s.email()).isEqualTo("custom@artelier.com");
        }
    }

    // =========================================================
    // Orden de operaciones
    // =========================================================

    @Nested
    @DisplayName("orden de operaciones — BRUTAL")
    class OrderOfOperations {

        @Test
        @DisplayName("la búsqueda del usuario ocurre ANTES de llamar a Brevo")
        void lookupBeforeBrevo() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);

            InOrder order = inOrder(userEmailRepository, brevoService);
            order.verify(userEmailRepository).findByEmail(TO);
            order.verify(brevoService).sendTransacEmail(any());
        }

        @Test
        @DisplayName("si el repositorio lanza excepción, Brevo NO se llama")
        void repoExceptionPreventsBrevoCall() {
            when(userEmailRepository.findByEmail(TO))
                    .thenThrow(new RuntimeException("DB down"));

            assertThatThrownBy(() -> sender.sendPasswordReset(TO, TOKEN))
                    .isInstanceOf(RuntimeException.class)
                    .hasMessage("DB down");

            verifyNoInteractions(brevoService);
        }
    }

    // =========================================================
    // Idempotencia
    // =========================================================

    @Nested
    @DisplayName("idempotencia — BRUTAL")
    class Idempotency {

        @Test
        @DisplayName("dos llamadas con el mismo token generan DOS emails (no hay dedup)")
        void twoCallsSendTwoEmails() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id1"));

            sender.sendPasswordReset(TO, TOKEN);
            sender.sendPasswordReset(TO, TOKEN);

            verify(brevoService, times(2)).sendTransacEmail(any());
        }

        @Test
        @DisplayName("el token NO se modifica entre llamadas (no hay rotación en el sender)")
        void tokenNotMutatedBetweenCalls() {
            when(userEmailRepository.findByEmail(TO)).thenReturn(Optional.of(userEmailOf(USERNAME)));
            when(brevoService.sendTransacEmail(any())).thenReturn(okResponse("id"));

            sender.sendPasswordReset(TO, TOKEN);
            sender.sendPasswordReset(TO, TOKEN);

            ArgumentCaptor<SendSmtpEmail> captor = ArgumentCaptor.forClass(SendSmtpEmail.class);
            verify(brevoService, times(2)).sendTransacEmail(captor.capture());

            String link1 = (String) captor.getAllValues().get(0).params().get("PASSWORD_RESET_LINK");
            String link2 = (String) captor.getAllValues().get(1).params().get("PASSWORD_RESET_LINK");

            // El sender es stateless: mismo token → mismo link
            assertThat(link1).isEqualTo(link2);
        }
    }
}