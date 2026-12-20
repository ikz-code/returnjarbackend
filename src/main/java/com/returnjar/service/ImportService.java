package com.returnjar.service;

import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.DraftApprovalRequest;
import com.returnjar.model.ImportDraftView;
import com.returnjar.model.ImportView;
import com.returnjar.model.ReturnView;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ImportService {
    private final JdbcTemplate jdbc;
    private final EmailParser parser;
    private final OcrService ocr;
    private final GmailClient gmail;
    private final ReturnService returns;

    public ImportService(
        JdbcTemplate jdbc, EmailParser parser, OcrService ocr, GmailClient gmail, ReturnService returns
    ) {
        this.jdbc = jdbc;
        this.parser = parser;
        this.ocr = ocr;
        this.gmail = gmail;
        this.returns = returns;
    }

    private static String safeMessageId(String messageId, byte[] raw) {
        return messageId == null || messageId.length() > 320 ? sha256(raw) : messageId;
    }

    @Transactional
    public ImportView importPastedText(String email, String text) {
        if (text == null || text.isBlank() || text.length() > 25_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Text must contain between 1 and 25000 characters");
        }
        return createImport(email, "PASTE", null, parser.parseText(text, null, null));
    }

    @Transactional
    public ImportView importEml(String email, byte[] raw) {
        if (raw.length == 0 || raw.length > 10 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email file must be between 1 byte and 10 MB");
        }
        EmailParser.ParsedMessage message;
        try {
            message = parser.parseEmail(raw);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The email could not be parsed");
        }
        return createImport(email, "EML", safeMessageId(message.messageId(), raw), message.candidate());
    }

    @Transactional
    public ImportView importScreenshot(String email, byte[] image) {
        String text = ocr.readText(image);
        if (text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "No readable text was found in the screenshot");
        }
        return createImport(email, "SCREENSHOT", null, parser.parseText(text, null, null));
    }

    public List<GmailClient.GmailMessage> searchGmail(String accessToken, Integer requestedDays) {
        int days = requestedDays == null ? 30 : requestedDays;
        if (days != 30 && days != 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gmail search supports 30 or 60 days");
        }
        if (accessToken == null || accessToken.isBlank() || accessToken.length() > 4096) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Gmail access token is required");
        }
        return gmail.search(accessToken, days);
    }

    @Transactional
    public List<ImportView> importSelectedGmail(String email, String accessToken, List<String> messageIds) {
        if (accessToken == null || accessToken.isBlank() || accessToken.length() > 4096) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Gmail access token is required");
        }
        List<GmailClient.GmailMessage> selected = gmail.fetchSelected(accessToken, messageIds);
        return selected.stream().map(message -> {
            try {
                return createImport(email, "GMAIL", message.id(), parser.parseEmail(message.raw()).candidate());
            } catch (IllegalArgumentException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "A selected Gmail message could not be parsed");
            }
        }).toList();
    }

    @Transactional
    public ImportView importForwarded(String alias, byte[] raw) {
        String email = jdbc.query("""
                SELECT u.email
                FROM email_inboxes i
                JOIN app_users u ON u.id = i.user_id
                WHERE split_part(i.alias_address, '@', 1) = ?
                """,
            (rs, rowNum) -> rs.getString("email"), alias).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Inbox alias not found"));
        EmailParser.ParsedMessage message;
        try {
            message = parser.parseEmail(raw);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The email could not be parsed");
        }
        return createImport(email, "FORWARDED", safeMessageId(message.messageId(), raw), message.candidate());
    }

    public List<ImportView> list(String email) {
        List<UUID> ids = jdbc.query("""
                SELECT i.id FROM email_imports i JOIN app_users u ON u.id = i.user_id
                WHERE u.email = ? ORDER BY i.created_at DESC
                """, (rs, rowNum) -> rs.getObject("id", UUID.class), email.toLowerCase(Locale.ROOT));
        return ids.stream().map(id -> get(email, id)).toList();
    }

    public ImportView get(String email, UUID importId) {
        ImportHeader header = jdbc.query("""
                SELECT i.id, i.source, i.status, i.created_at
                FROM email_imports i JOIN app_users u ON u.id = i.user_id
                WHERE u.email = ? AND i.id = ?
                """,
            (rs, rowNum) -> new ImportHeader(
                rs.getObject("id", UUID.class),
                rs.getString("source"),
                rs.getString("status"),
                rs.getTimestamp("created_at").toInstant()),
            email.toLowerCase(Locale.ROOT), importId).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Import not found"));
        List<ImportDraftView> items = jdbc.query("""
                SELECT id, retailer, item_name, order_reference, return_deadline, refund_amount,
                       currency, confidence, review_state, version, return_id
                FROM email_import_items
                WHERE user_id = (SELECT id FROM app_users WHERE email = ?) AND import_id = ?
                ORDER BY created_at ASC
                """,
            (rs, rowNum) -> new ImportDraftView(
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
                rs.getObject("return_id", UUID.class)),
            email.toLowerCase(Locale.ROOT), importId);
        return new ImportView(header.id(), header.source(), header.status(), header.createdAt(), items);
    }

    @Transactional
    public ImportView approve(
        String email, UUID importId, UUID itemId, DraftApprovalRequest request
    ) {
        DraftData draft = jdbc.query("""
                SELECT d.retailer, d.item_name, d.order_reference, d.return_deadline,
                       d.refund_amount, d.currency, d.review_state, d.version
                FROM email_import_items d
                JOIN email_imports i ON i.id = d.import_id
                JOIN app_users u ON u.id = d.user_id
                WHERE u.email = ? AND i.id = ? AND d.id = ?
                FOR UPDATE
                """,
            (rs, rowNum) -> new DraftData(
                rs.getString("retailer"),
                rs.getString("item_name"),
                rs.getString("order_reference"),
                rs.getObject("return_deadline", LocalDate.class),
                rs.getBigDecimal("refund_amount"),
                rs.getString("currency").trim(),
                rs.getString("review_state"),
                rs.getLong("version")),
            email.toLowerCase(Locale.ROOT), importId, itemId).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Import draft not found"));
        if (!"REVIEW".equals(draft.reviewState())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft has already been reviewed");
        }
        if (draft.version() != request.expectedVersion()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft was changed; reload and try again");
        }
        String retailer = choose(request.retailer(), draft.retailer());
        String itemName = choose(request.itemName(), draft.itemName());
        String orderReference = choose(request.orderReference(), draft.orderReference());
        if (retailer == null || retailer.isBlank()
            || (itemName == null || itemName.isBlank()) && (orderReference == null || orderReference.isBlank())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Retailer and an item name or order reference are required for approval");
        }
        BigDecimal amount = request.refundAmount() == null ? draft.amount() : request.refundAmount();
        if (amount != null && amount.signum() < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Refund amount cannot be negative");
        }
        String currency = choose(request.currency(), draft.currency());
        if (currency == null || !currency.matches("[A-Za-z]{3}")) {
            currency = "USD";
        }
        CreateReturnRequest createRequest = new CreateReturnRequest(
            retailer,
            itemName,
            orderReference,
            request.purchasedAt(),
            request.returnDeadline() == null ? draft.deadline() : request.returnDeadline(),
            request.reason(),
            amount,
            currency);
        ReturnView created = returns.create(email, createRequest);
        int updated = jdbc.update("""
            UPDATE email_import_items
            SET review_state = 'APPROVED', return_id = ?, version = version + 1
            WHERE id = ? AND import_id = ? AND version = ? AND review_state = 'REVIEW'
            """, created.id(), itemId, importId, request.expectedVersion());
        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft was changed; reload and try again");
        }
        refreshImportStatus(importId);
        return get(email, importId);
    }

    @Transactional
    public ImportView reject(String email, UUID importId, UUID itemId, long expectedVersion) {
        int updated = jdbc.update("""
            UPDATE email_import_items
            SET review_state = 'REJECTED', version = version + 1
            WHERE id = ? AND import_id = ?
              AND user_id = (SELECT id FROM app_users WHERE email = ?)
              AND version = ? AND review_state = 'REVIEW'
            """, itemId, importId, email.toLowerCase(Locale.ROOT), expectedVersion);
        if (updated != 1) {
            get(email, importId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft was changed; reload and try again");
        }
        refreshImportStatus(importId);
        return get(email, importId);
    }

    private ImportView createImport(
        String email, String source, String sourceKey, EmailParser.Candidate candidate
    ) {
        UUID userId = userId(email);
        UUID importId = UUID.randomUUID();
        int inserted = jdbc.update("""
            INSERT INTO email_imports (id, user_id, source, source_key)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (user_id, source, source_key) DO NOTHING
            """, importId, userId, source, sourceKey);
        if (inserted == 0) {
            importId = jdbc.query("""
                    SELECT id FROM email_imports
                    WHERE user_id = ? AND source = ? AND source_key = ?
                    """, (rs, rowNum) -> rs.getObject("id", UUID.class), userId, source, sourceKey)
                .stream().findFirst()
                .orElseThrow(() -> new IllegalStateException("Duplicate import could not be loaded"));
            return get(email, importId);
        }
        jdbc.update("""
            INSERT INTO email_import_items
                (id, import_id, user_id, retailer, item_name, order_reference,
                 return_deadline, refund_amount, currency, confidence)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, UUID.randomUUID(), importId, userId, candidate.retailer(), candidate.itemName(),
            candidate.orderReference(), candidate.returnDeadline(), candidate.refundAmount(),
            candidate.currency(), candidate.confidence());
        return get(email, importId);
    }

    private UUID userId(String email) {
        return jdbc.query("SELECT id FROM app_users WHERE email = ?",
            (rs, rowNum) -> rs.getObject("id", UUID.class), email.toLowerCase(Locale.ROOT)).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
    }

    private void refreshImportStatus(UUID importId) {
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

    private static String choose(String preferred, String fallback) {
        return preferred == null || preferred.isBlank() ? fallback : preferred.trim();
    }

    private static String sha256(byte[] value) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Message deduplication is unavailable", exception);
        }
    }

    private record ImportHeader(UUID id, String source, String status, Instant createdAt) {}
    private record DraftData(
        String retailer, String itemName, String orderReference, LocalDate deadline,
        BigDecimal amount, String currency, String reviewState, long version
    ) {}
}
