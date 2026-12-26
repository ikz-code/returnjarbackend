package com.returnjar.service;

public interface PasswordResetEmailSender {
    void sendPasswordReset(String recipientEmail, String rawToken);
}
