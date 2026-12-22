package com.returnjar.data;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class AccountRepository {
    private final JdbcTemplate jdbc;

    public AccountRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void createInbox(UUID userId, String address) {
        jdbc.update("INSERT INTO email_inboxes (id, user_id, alias_address) VALUES (?, ?, ?)",
            UUID.randomUUID(), userId, address);
    }

    public Optional<AccountProfile> findProfileByEmail(String email) {
        return jdbc.query("""
                SELECT u.id, u.email, i.alias_address
                FROM app_users u
                LEFT JOIN email_inboxes i ON i.user_id = u.id
                WHERE u.email = ?
                """,
            (rs, rowNum) -> new AccountProfile(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("alias_address")),
            email).stream().findFirst();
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
                WHERE split_part(i.alias_address, '@', 1) = ?
                """,
            (rs, rowNum) -> new AccountProfile(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("alias_address")),
            alias).stream().findFirst();
    }

    public record AccountProfile(UUID id, String email, String inboxAddress) {}
}
