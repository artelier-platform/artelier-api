package com.artelier.api.integration.mail.dto.request;

import lombok.Builder;
import org.hibernate.validator.constraints.URL;
import org.jspecify.annotations.NonNull;

import java.util.Arrays;
import java.util.Objects;

/**
 * Data Transfer Object (DTO) representing an attachment for Brevo SMTP emails.
 * Maps to the {@code SendSmtpEmailAttachment} model from Brevo's official API specification.
 *
 * <p>Because {@code content} is a {@code byte[]}, {@link #equals(Object)},
 * {@link #hashCode()} and {@link #toString()} are overridden to operate on the
 * array's contents rather than its identity.</p>
 *
 * @param url     Absolute URL of the attachment (no local file) (optional).
 * @param content Base64 encoded chunk data of the attachment generated on the fly (optional).
 * @param name    Name of the attachment. Required if {@code content} is passed (optional).
 */
@SuppressWarnings("unused")
@Builder
public record SendSmtpEmailAttachment(

        @URL(message = "Attachment URL must be a valid absolute URL")
        String url,

        byte[] content,

        String name

) {

        @Override
        public boolean equals(Object o) {
                if (this == o) {
                        return true;
                }
                if (!(o instanceof SendSmtpEmailAttachment(String url1, byte[] content1, String name1))) {
                        return false;
                }
                return Objects.equals(url, url1)
                        && Arrays.equals(content, content1)
                        && Objects.equals(name, name1);
        }

        @Override
        public int hashCode() {
                int result = Objects.hash(url, name);
                result = 31 * result + Arrays.hashCode(content);
                return result;
        }

        @Override
        public @NonNull String toString() {
                return "SendSmtpEmailAttachment[url=" + url
                        + ", contentLength=" + (content == null ? 0 : content.length)
                        + ", name=" + name + "]"; // NOSONAR java:S6218 - avoid dumping binary payloads into logs
        }
}