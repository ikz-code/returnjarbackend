package com.returnjar.data;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Repository
public class PasswordResetTokenRepository {
    private final JdbcTemplate jdbc;

    public PasswordResetTokenRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void invalidateActiveForUser(UUID userId) {
        jdbc.update("""
            UPDATE password_reset_tokens
            SET used_at = now()
            WHERE user_id = ? AND used_at IS NULL
            """, userId);
    }

    public void create(String tokenHash, UUID userId, Instant expiresAt) {
        jdbc.update("""
            INSERT INTO password_reset_tokens (token_hash, user_id, expires_at)
            VALUES (?, ?, ?)
            """, tokenHash, userId, Timestamp.from(expiresAt));
    }

    public Optional<UUID> consumeIfValid(String tokenHash) {
        return jdbc.query("""
            UPDATE password_reset_tokens
            SET used_at = now()
            WHERE token_hash = ? AND used_at IS NULL AND expires_at > now()
            RETURNING user_id
            """, (rs, rowNum) -> rs.getObject("user_id", UUID.class), tokenHash)
            .stream().findFirst();
    }
}
