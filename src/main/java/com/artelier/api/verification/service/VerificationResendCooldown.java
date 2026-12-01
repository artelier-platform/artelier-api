package com.artelier.api.verification.service;

import com.artelier.api.verification.exception.VerificationResendTooSoonException;

import java.util.UUID;

/**
 * Limits how often a verification email can be re-requested for the same
 * email record.
 *
 * <p>Implementations enforce a per-record cooldown window: the first request
 * succeeds and starts the window, subsequent requests within the window are
 * rejected, and requests after the window elapses succeed again and restart
 * it. This protects against two distinct problems: accidental resend storms
 * caused by a user clicking the "resend" button repeatedly, and deliberate
 * abuse aimed at exhausting the mail provider's quota or the recipient's
 * inbox.</p>
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li>The operation is <b>atomic</b>: concurrent calls for the same
 *       {@code emailId} must not both succeed. Implementations backed by a
 *       shared store (Redis, database) are responsible for providing the
 *       necessary atomicity (e.g. {@code SET NX EX} or an {@code INSERT}
 *       guarded by a unique constraint).</li>
 *   <li>The operation is <b>side-effecting</b>: a successful call records the
 *       attempt and starts (or restarts) the cooldown window. Callers must
 *       therefore invoke it <em>only</em> when they actually intend to send
 *       the email, not as a dry-run check.</li>
 *   <li>The operation is <b>not idempotent</b>: two consecutive successful
 *       calls within the cooldown are expected to fail the second one, even
 *       if they come from the same logical flow.</li>
 * </ul>
 *
 * <h2>Failure semantics</h2>
 * <p>The only failure mode exposed to callers is
 * {@link VerificationResendTooSoonException}, which carries the remaining
 * wait time in its message. Infrastructure failures (store unavailable,
 * serialization error) are expected to propagate as runtime exceptions so
 * that the caller's flow fails loudly rather than silently bypassing the
 * cooldown.</p>
 *
 * <p>This is a synchronous, request-scoped guard: it is not intended for the
 * Kafka consumer path, where events are already deduplicated by Kafka's
 * offset commit semantics and where the retry/DLT policy governs failure
 * handling.</p>
 */
public interface VerificationResendCooldown {

    /**
     * Registers a resend attempt for the given email record, or rejects it if
     * the cooldown window is still active.
     *
     * <p>On success, the attempt is recorded and the cooldown window is
     * started (or restarted) for the given {@code emailId}. On rejection, no
     * state is changed and the remaining wait time is reported through the
     * exception message.</p>
     *
     * <p>The window is scoped to a single {@code emailId}, not to the
     * underlying user: two different email addresses belonging to the same
     * user have independent cooldowns, and the same address shared across
     * multiple records (if the uniqueness constraint were ever relaxed)
     * would have independent cooldowns per record.</p>
     *
     * @param emailId the identifier of the email record; must not be
     *                {@code null}
     * @throws VerificationResendTooSoonException if a verification email was
     *         requested for this record within the cooldown window; the
     *         exception message reports the remaining wait time in seconds
     * @throws IllegalArgumentException           if {@code emailId} is
     *                                            {@code null}
     */
    void acquireOrThrow(UUID emailId);
}