package com.returnjar.data;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountRepository {
    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void create(UUID id, String email, String passwordHash) {
        jdbc.update("INSERT INTO app_users (id, email, password_hash) VALUES (?, ?, ?)",
            id, email, passwordHash);
    }

    public void createInbox(UUID userId, String address) {
        jdbc.update("INSERT INTO email_inboxes (id, user_id, alias_address) VALUES (?, ?, ?)",
            UUID.randomUUID(), userId, address);
    }

    public void createInboxIfMissing(UUID userId, String address) {
        jdbc.update("""
                INSERT INTO email_inboxes (id, user_id, alias_address)
                VALUES (?, ?, ?)
                ON CONFLICT (user_id) DO NOTHING
                """,
            UUID.randomUUID(), userId, address);
    }

    public Optional<AccountProfile> findProfileByEmail(String email) {
        return jdbc.query("""
                SELECT u.id, u.email, i.alias_address
                FROM app_users u
                LEFT JOIN email_inboxes i ON i.user_id = u.id
                WHERE lower(btrim(u.email)) = lower(btrim(?))
                """,
            (rs, rowNum) -> new AccountProfile(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("alias_address")),
            email).stream().findFirst();
    }

    public Optional<Credentials> findCredentialsByEmail(String email) {
        return jdbc.query("SELECT email, password_hash FROM app_users WHERE lower(btrim(email)) = lower(btrim(?))",
            (rs, rowNum) -> new Credentials(rs.getString("email"), rs.getString("password_hash")),
            email).stream().findFirst();
    }

    public void updatePasswordHash(UUID userId, String passwordHash) {
        jdbc.update("UPDATE app_users SET password_hash = ? WHERE id = ?", passwordHash, userId);
    }

    public Optional<UUID> findIdByEmail(String email) {
        return jdbc.query("SELECT id FROM app_users WHERE email = ?",
            (rs, rowNum) -> rs.getObject("id", UUID.class), email).stream().findFirst();
    }

    public Optional<AccountProfile> findByInboxAlias(String alias) {
        return jdbc.query("""
                SELECT u.id, u.email, i.alias_address
                FROM email_inboxes i
                JOIN app_users u ON u.id = i.user_id
                WHERE lower(split_part(i.alias_address, '@', 1)) = lower(?)
                """,
            (rs, rowNum) -> new AccountProfile(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("alias_address")),
            alias).stream().findFirst();
    }

    public List<AccountSummary> findAllSummaries() {
        return jdbc.query("""
                SELECT id, email, created_at
                FROM app_users
                ORDER BY created_at DESC, email ASC
                """,
            (rs, rowNum) -> new AccountSummary(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getTimestamp("created_at").toInstant()));
    }

    public record AccountProfile(UUID id, String email, String inboxAddress) {}
    public record Credentials(String email, String passwordHash) {}
    public record AccountSummary(UUID id, String email, java.time.Instant createdAt) {}
}
