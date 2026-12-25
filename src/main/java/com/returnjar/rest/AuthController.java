package com.returnjar.rest;

import com.returnjar.model.AccountView;
import com.returnjar.service.AccountService;
import com.returnjar.service.PasswordResetService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AccountService accounts;
    private final PasswordResetService passwordResets;

    public AuthController(AccountService accounts, PasswordResetService passwordResets) {
        this.accounts = accounts;
        this.passwordResets = passwordResets;
    }

    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken csrfToken) {
        return new CsrfResponse(csrfToken.getHeaderName(), csrfToken.getToken());
    }

    @PostMapping("/register")
    public AccountView register(@Valid @RequestBody RegisterRequest request) {
        return accounts.register(request.email(), request.password());
    }

    @PostMapping("/password-reset")
    public MessageResponse requestPasswordReset(@Valid @RequestBody PasswordResetRequest request) {
        passwordResets.requestReset(request.email());
        return new MessageResponse(
            "If an account exists for that email, a password reset link will be sent.");
    }

    @PostMapping("/password-reset/confirm")
    public MessageResponse confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        passwordResets.confirmReset(request.token(), request.password());
        return new MessageResponse("Your password has been reset. You can now sign in.");
    }

    @GetMapping("/me")
    public AccountView me(Authentication authentication) {
        return accounts.getAccount(authentication.getName());
    }

    public record RegisterRequest(
        @NotBlank @Email @Size(max = 320) String email,
        @NotBlank @Size(min = 12, max = 72) String password
    ) {}

    public record PasswordResetRequest(@NotBlank @Email @Size(max = 320) String email) {}
    public record PasswordResetConfirmRequest(
        @NotBlank @Size(max = 128) String token,
        @NotBlank @Size(min = 12, max = 72) String password
    ) {}
    public record MessageResponse(String message) {}
    public record CsrfResponse(String headerName, String token) {}
}
