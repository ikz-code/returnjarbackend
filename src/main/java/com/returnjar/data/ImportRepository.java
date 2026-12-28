package com.returnjar.data;

import com.returnjar.model.ImportDraftView;
import com.returnjar.model.ImportCandidate;
import com.returnjar.model.ImportView;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ImportRepository {
    private final JdbcTemplate jdbc;

    public ImportRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public CreatedImport createOrGet(UUID userId, String source, String sourceKey) {
        UUID importId = UUID.randomUUID();
        int inserted = jdbc.update("""
            INSERT INTO email_imports (id, user_id, source, source_key)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (user_id, source, source_key) DO NOTHING
            """, importId, userId, source, sourceKey);
        if (inserted == 1) {
            return new CreatedImport(importId, true);
        }
        UUID existingId = jdbc.query("""
                SELECT id FROM email_imports
                WHERE user_id = ? AND source = ? AND source_key = ?
                """, (rs, rowNum) -> rs.getObject("id", UUID.class), userId, source, sourceKey)
            .stream().findFirst()
            .orElseThrow(() -> new IllegalStateException("Duplicate import could not be loaded"));
        return new CreatedImport(existingId, false);
    }

    public void addDraft(UUID importId, UUID userId, ImportCandidate candidate) {
        String retailer = candidate.retailer() == null || candidate.retailer().isBlank()
            ? "Unknown retailer" : candidate.retailer().trim();
        jdbc.update("""
            INSERT INTO email_import_items
                (id, import_id, user_id, retailer, item_name, order_reference,
                 return_deadline, refund_amount, currency, confidence, detected_status)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), importId, userId, retailer, candidate.itemName(),
            candidate.orderReference(), candidate.returnDeadline(), candidate.refundAmount(),
            candidate.currency(), candidate.confidence(),
            candidate.detectedStatus() == null ? null : candidate.detectedStatus().name());
    }

    public List<UUID> findIdsForOwner(String email) {
        return jdbc.query("""
                SELECT i.id FROM email_imports i JOIN app_users u ON u.id = i.user_id
                WHERE u.email = ? ORDER BY i.created_at DESC
                """, (rs, rowNum) -> rs.getObject("id", UUID.class), email);
    }

    public Optional<ImportView> findByOwner(String email, UUID importId) {
        Optional<ImportHeader> header = jdbc.query("""
                SELECT i.id, i.source, i.status, i.created_at
                FROM email_imports i JOIN app_users u ON u.id = i.user_id
                WHERE u.email = ? AND i.id = ?
                """,
            (rs, rowNum) -> new ImportHeader(
                rs.getObject("id", UUID.class),
                rs.getString("source"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant()),
            email, importId).stream().findFirst();
        return header.map(value -> new ImportView(value.id(), value.source(), value.status(),
            value.createdAt(), findDrafts(email, importId)));
    }

    public Optional<ImportDraftView> findDraftForUpdate(String email, UUID importId, UUID itemId) {
        return jdbc.query("""
                SELECT d.id, d.retailer, d.item_name, d.order_reference, d.return_deadline,
                       d.refund_amount, d.currency, d.confidence, d.review_state, d.version, d.return_id, d.detected_status
                FROM email_import_items d
                JOIN email_imports i ON i.id = d.import_id
                JOIN app_users u ON u.id = d.user_id
                WHERE u.email = ? AND i.id = ? AND d.id = ?
                FOR UPDATE
                """,
            (rs, rowNum) -> mapDraft(rs),
            email, importId, itemId).stream().findFirst();
    }

    public int approveDraft(UUID importId, UUID itemId, long expectedVersion, UUID returnId) {
        return jdbc.update("""
            UPDATE email_import_items
            SET review_state = 'APPROVED', return_id = ?, version = version + 1
            WHERE id = ? AND import_id = ? AND version = ? AND review_state = 'REVIEW'
            """, returnId, itemId, importId, expectedVersion);
    }

    public int rejectDraft(String email, UUID importId, UUID itemId, long expectedVersion) {
        return jdbc.update("""
            UPDATE email_import_items
            SET review_state = 'REJECTED', version = version + 1
            WHERE id = ? AND import_id = ?
              AND user_id = (SELECT id FROM app_users WHERE email = ?)
              AND version = ? AND review_state = 'REVIEW'
            """, itemId, importId, email, expectedVersion);
    }

    public void refreshStatus(UUID importId) {
        jdbc.update("""
            UPDATE email_imports SET status = CASE
                WHEN EXISTS (SELECT 1 FROM email_import_items WHERE import_id = ? AND review_state = 'REVIEW')
                    THEN 'PARTIAL'
                WHEN EXISTS (SELECT 1 FROM email_import_items WHERE import_id = ? AND review_state = 'APPROVED')
                    THEN 'APPROVED'
                ELSE 'REJECTED'
            END
            WHERE id = ?
            """, importId, importId, importId);
    }

    private List<ImportDraftView> findDrafts(String email, UUID importId) {
        return jdbc.query("""
                SELECT d.id, d.retailer, d.item_name, d.order_reference, d.return_deadline,
                       d.refund_amount, d.currency, d.confidence, d.review_state, d.version, d.return_id, d.detected_status
                FROM email_import_items d
                WHERE d.user_id = (SELECT id FROM app_users WHERE email = ?) AND d.import_id = ?
                ORDER BY d.created_at ASC
                """,
            (rs, rowNum) -> mapDraft(rs),
            email, importId);
    }

    private static ImportDraftView mapDraft(ResultSet rs) throws SQLException {
        return new ImportDraftView(
            rs.getObject("id", UUID.class),
            rs.getString("retailer"),
            rs.getString("item_name"),
            rs.getString("order_reference"),
            rs.getObject("return_deadline", LocalDate.class),
            rs.getBigDecimal("refund_amount"),
            rs.getString("currency").trim(),
            rs.getDouble("confidence"),
            rs.getString("review_state"),
            rs.getLong("version"),
            rs.getObject("return_id", UUID.class),
            rs.getString("detected_status") == null ? null : com.returnjar.model.ReturnStatus.valueOf(rs.getString("detected_status")));
    }

    public record CreatedImport(UUID id, boolean created) {}
    private record ImportHeader(UUID id, String source, String status, Instant createdAt) {}
}
