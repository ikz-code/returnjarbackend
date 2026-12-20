package com.returnjar.service;

import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.ReturnEventView;
import com.returnjar.model.ReturnStatus;
import com.returnjar.model.ReturnView;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class ReturnService {
    private static final String RETURN_SELECT = """
        SELECT r.id, o.retailer, r.item_name, o.order_reference, o.purchased_at,
               r.status, r.reason, r.return_deadline, r.refund_amount, r.currency,
               r.version, r.created_at, r.updated_at
        FROM tracked_returns r
        JOIN orders o ON o.id = r.order_id
        JOIN app_users u ON u.id = r.user_id
        """;

    private final JdbcTemplate jdbc;

    public ReturnService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public ReturnView create(String email, CreateReturnRequest request) {
        String itemName = blankToNull(request.itemName());
        String orderReference = blankToNull(request.orderReference());
        if (itemName == null && orderReference == null) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "An item name or order reference is required");
        }
        if (request.refundAmount() != null
            && (request.refundAmount().signum() < 0 || request.refundAmount().scale() > 2
                || request.refundAmount().precision() - request.refundAmount().scale() > 10)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Refund amount must fit a 10-digit amount with 2 decimals");
        }
        UUID userId = userId(email);
        String retailer = request.retailer().trim();
        UUID orderId = findOrder(userId, retailer, orderReference);
        if (orderId == null) {
            orderId = UUID.randomUUID();
            jdbc.update("""
                INSERT INTO orders (id, user_id, retailer, order_reference, purchased_at)
                VALUES (?, ?, ?, ?, ?)
                """, orderId, userId, retailer, orderReference, request.purchasedAt());
        }

        UUID returnId = UUID.randomUUID();
        String currency = request.currency() == null || request.currency().isBlank()
            ? "USD" : request.currency().toUpperCase(Locale.ROOT);
        jdbc.update("""
            INSERT INTO tracked_returns
                (id, user_id, order_id, item_name, status, reason, return_deadline,
                 refund_amount, currency)
            VALUES (?, ?, ?, ?, 'TO_RETURN', ?, ?, ?, ?)
            """, returnId, userId, orderId, itemName,
            blankToNull(request.reason()), request.returnDeadline(), request.refundAmount(), currency);
        addEvent(userId, returnId, "CREATED",
            request.returnDeadline() == null ? "Return created; check the order for its deadline." : "Return created.");
        return get(email, returnId);
    }

    public List<ReturnView> list(String email, ReturnStatus status, String retailer) {
        StringBuilder sql = new StringBuilder(RETURN_SELECT).append(" WHERE u.email = ?");
        if (status != null) {
            sql.append(" AND r.status = ?");
        }
        if (retailer != null && !retailer.isBlank()) {
            sql.append(" AND lower(o.retailer) = lower(?)");
        }
        sql.append(" ORDER BY r.return_deadline ASC NULLS LAST, r.created_at DESC");
        if (status == null && (retailer == null || retailer.isBlank())) {
            return jdbc.query(sql.toString(), returnMapper(), email.toLowerCase(Locale.ROOT));
        }
        if (status == null) {
            return jdbc.query(sql.toString(), returnMapper(), email.toLowerCase(Locale.ROOT), retailer.trim());
        }
        if (retailer == null || retailer.isBlank()) {
            return jdbc.query(sql.toString(), returnMapper(), email.toLowerCase(Locale.ROOT), status.name());
        }
        return jdbc.query(sql.toString(), returnMapper(), email.toLowerCase(Locale.ROOT), status.name(), retailer.trim());
    }

    public ReturnView get(String email, UUID id) {
        return jdbc.query(RETURN_SELECT + " WHERE u.email = ? AND r.id = ?",
            returnMapper(), email.toLowerCase(Locale.ROOT), id).stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Return not found"));
    }

    public List<ReturnEventView> events(String email, UUID returnId) {
        get(email, returnId);
        return jdbc.query("""
                SELECT e.id, e.event_type, e.note, e.occurred_at
                FROM return_events e
                JOIN app_users u ON u.id = e.user_id
                WHERE u.email = ? AND e.return_id = ?
                ORDER BY e.occurred_at ASC
                """,
            (rs, rowNum) -> new ReturnEventView(
                rs.getObject("id", UUID.class),
                rs.getString("event_type"),
                rs.getString("note"),
                rs.getTimestamp("occurred_at").toInstant()),
            email.toLowerCase(Locale.ROOT), returnId);
    }

    @Transactional
    public ReturnView updateStatus(
        String email, UUID returnId, ReturnStatus status, long expectedVersion, String note
    ) {
        UUID userId = userId(email);
        ReturnView current = get(email, returnId);
        if (current.version() != expectedVersion) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Return was changed; reload and try again");
        }
        int updated = jdbc.update("""
            UPDATE tracked_returns
            SET status = ?, version = version + 1, updated_at = now()
            WHERE id = ? AND user_id = ? AND version = ?
            """, status.name(), returnId, userId, expectedVersion);
        if (updated != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Return was changed; reload and try again");
        }
        addEvent(userId, returnId, "STATUS_CHANGED", blankToNull(note));
        return get(email, returnId);
    }

    public Dashboard dashboard(String email) {
        List<ReturnView> items = list(email, null, null);
        long toReturn = items.stream().filter(item -> item.status() == ReturnStatus.TO_RETURN).count();
        long refundPending = items.stream().filter(item -> item.status() == ReturnStatus.REFUND_PENDING).count();
        long completed = items.stream().filter(item -> item.status() == ReturnStatus.COMPLETED).count();
        return new Dashboard(toReturn, refundPending, completed, items);
    }

    private UUID findOrder(UUID userId, String retailer, String orderReference) {
        if (orderReference == null) {
            return null;
        }
        return jdbc.query("""
                SELECT id FROM orders
                WHERE user_id = ? AND lower(retailer) = lower(?) AND order_reference = ?
                ORDER BY created_at DESC LIMIT 1
                """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            userId, retailer, orderReference).stream().findFirst().orElse(null);
    }

    private UUID userId(String email) {
        return jdbc.query("SELECT id FROM app_users WHERE email = ?",
            (rs, rowNum) -> rs.getObject("id", UUID.class), email.toLowerCase(Locale.ROOT))
            .stream().findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
    }

    private void addEvent(UUID userId, UUID returnId, String type, String note) {
        jdbc.update("""
            INSERT INTO return_events (id, user_id, return_id, event_type, note)
            VALUES (?, ?, ?, ?, ?)
            """, UUID.randomUUID(), userId, returnId, type, note);
    }

    private RowMapper<ReturnView> returnMapper() {
        return (rs, rowNum) -> {
            BigDecimal amount = rs.getBigDecimal("refund_amount");
            LocalDate deadline = rs.getObject("return_deadline", LocalDate.class);
            ReturnStatus status = ReturnStatus.valueOf(rs.getString("status"));
            return new ReturnView(
                rs.getObject("id", UUID.class),
                rs.getString("retailer"),
                rs.getString("item_name"),
                rs.getString("order_reference"),
                rs.getObject("purchased_at", LocalDate.class),
                status,
                rs.getString("reason"),
                deadline,
                status == ReturnStatus.TO_RETURN && deadline == null,
                amount,
                rs.getString("currency").trim(),
                amount != null && amount.compareTo(new BigDecimal("100.00")) > 0,
                rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("updated_at").toInstant());
        };
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public record Dashboard(long toReturn, long refundPending, long completed, List<ReturnView> returns) {}
}
