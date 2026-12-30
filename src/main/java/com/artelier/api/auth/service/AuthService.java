package com.artelier.api.auth.service;

import com.artelier.api.auth.dto.request.*;
import com.artelier.api.auth.dto.response.AuthResponse;
import com.artelier.api.auth.dto.response.PasswordRecoveryResponse;
import com.artelier.api.user.dto.response.UserProfileResponse;

/**
 * Service contract defining core authentication operations, including user login,
 * registration, token refreshing, and session termination (logout).
 */
public interface AuthService {

    /**
     * Authenticates a user based on their login credentials and generates an authentication session response.
     *
     * @param loginRequest the DTO containing login credentials (e.g., username/email and password)
     * @return an {@link AuthResponse} containing access and refresh tokens along with session details
     */
    AuthResponse login(LoginRequest loginRequest);

    /**
     * Authenticates a user using a Google OpenID Connect ID token.
     *
     * <p>Validates the token signature, issuer, expiration, audience ({@code aud})
     * and {@code email_verified} claim. Resolves the existing account via
     * {@code user_identities} ({@code provider = "google"}), links or creates a
     * new {@code ACTIVE} {@code BUYER} account when appropriate, and issues a
     * new access/refresh token pair.</p>
     *
     * @param googleLoginRequest the DTO containing the raw Google ID token
     * @return an {@link AuthResponse} containing access and refresh tokens along with session details
     */
    AuthResponse loginWithGoogle(GoogleLoginRequest googleLoginRequest);

    /**
     * Registers a new user account in the system and returns the newly created user profile details.
     *
     * @param registerRequest the DTO containing user registration details
     * @return a {@link UserProfileResponse} containing the profile details of the newly registered user
     */
    UserProfileResponse register(RegisterRequest registerRequest);

    /**
     * Refreshes an existing user session by validating a refresh token and issuing a new access token.
     *
     * @param refreshToken the active refresh token string
     * @return an {@link AuthResponse} containing the renewed token set
     */
    AuthResponse refresh(String refreshToken);

    /**
     * Terminates an active user session by invalidating the provided refresh token.
     *
     * @param refreshToken the refresh token associated with the session to be closed
     */
    void logout(String refreshToken);

    /**
     * Initiates a password recovery process by sending a recovery email
     * when an account associated with the provided email exists.
     *
     * @param request the DTO containing the account email
     * @return a generic response that does not disclose account existence
     */
    PasswordRecoveryResponse forgotPassword(ForgotPasswordRequest request);

    /**
     * Resets a user's password after validating the recovery token.
     *
     * @param request the DTO containing the recovery token and new password
     * @return a response confirming the password reset
     */
    PasswordRecoveryResponse resetPassword(ResetPasswordRequest request);
}