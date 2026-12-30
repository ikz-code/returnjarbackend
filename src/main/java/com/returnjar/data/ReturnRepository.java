package com.returnjar.data;

import com.returnjar.model.ReturnEventView;
import com.returnjar.model.ReturnStatus;
import com.returnjar.model.ReturnView;
import com.returnjar.service.CarrierTrackingService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ReturnRepository {
    private static final String RETURN_SELECT = """
        SELECT r.id, o.retailer, r.item_name, o.order_reference, o.purchased_at,
               r.status, r.reason, r.return_deadline, r.refund_amount, r.currency, o.tracking_number,
               r.version, r.created_at, r.updated_at
        FROM tracked_returns r
        JOIN orders o ON o.id = r.order_id
        JOIN app_users u ON u.id = r.user_id
        """;

    private final JdbcTemplate jdbc;
    private final CarrierTrackingService carriers;

    public ReturnRepository(JdbcTemplate jdbc, CarrierTrackingService carriers) {
        this.jdbc = jdbc;
        this.carriers = carriers;
    }

    public Optional<UUID> findOrderId(UUID userId, String retailer, String orderReference) {
        if (orderReference == null) {
            return Optional.empty();
        }
        return jdbc.query("""
                SELECT id FROM orders
                WHERE user_id = ? AND lower(trim(retailer)) = lower(trim(?)) AND lower(trim(order_reference)) = lower(trim(?))
                ORDER BY created_at DESC LIMIT 1
                """,
            (rs, rowNum) -> rs.getObject("id", UUID.class),
            userId, retailer, orderReference).stream().findFirst();
    }

    public Optional<ReturnView> findExistingItem(UUID userId, UUID orderId, String itemName) {
        if (itemName == null || itemName.isBlank()) {
            return Optional.empty();
        }
        return jdbc.query(RETURN_SELECT + """
                WHERE r.user_id = ? AND r.order_id = ?
                  AND lower(trim(r.item_name)) = lower(trim(?))
                ORDER BY r.updated_at DESC LIMIT 1
                """, returnMapper(), userId, orderId, itemName).stream().findFirst();
    }

    public int updateImportedItem(
        UUID userId,
        UUID returnId,
        String itemName,
        String reason,
        LocalDate returnDeadline,
        BigDecimal refundAmount,
        String currency
    ) {
        return jdbc.update("""
            UPDATE tracked_returns
            SET item_name = COALESCE(?, item_name),
                reason = COALESCE(?, reason),
                return_deadline = COALESCE(?, return_deadline),
                refund_amount = COALESCE(?, refund_amount),
                currency = COALESCE(?, currency),
                version = version + 1,
                updated_at = now()
            WHERE id = ? AND user_id = ?
            """, itemName, reason, returnDeadline, refundAmount, currency, returnId, userId);
    }

    public Optional<ReturnView> findOnlyItemForOrder(UUID userId, UUID orderId) {
        List<ReturnView> items = jdbc.query(RETURN_SELECT + """
                WHERE r.user_id = ? AND r.order_id = ?
                ORDER BY r.created_at DESC LIMIT 2
                """, returnMapper(), userId, orderId);
        return items.size() == 1 ? Optional.of(items.get(0)) : Optional.empty();
    }

    public int updateImportedStatus(UUID userId, UUID returnId, ReturnStatus status) {
        return jdbc.update("""
            UPDATE tracked_returns
            SET status = ?, version = version + 1, updated_at = now()
            WHERE id = ? AND user_id = ?
            """, status.name(), returnId, userId);
    }

    public void updateOrderTracking(UUID userId, UUID orderId, String trackingNumber) {
        if (trackingNumber != null && !trackingNumber.isBlank()) {
            jdbc.update("UPDATE orders SET tracking_number = ? WHERE id = ? AND user_id = ?",
                trackingNumber.trim(), orderId, userId);
        }
    }

    public Optional<UUID> findOrderIdForReturn(UUID userId, UUID returnId) {
        return jdbc.query("SELECT order_id FROM tracked_returns WHERE id = ? AND user_id = ?",
            (rs, rowNum) -> rs.getObject("order_id", UUID.class), returnId, userId)
            .stream().findFirst();
    }

    public void updateOrderPurchaseDate(UUID userId, UUID orderId, LocalDate purchasedAt) {
        if (purchasedAt != null) {
            jdbc.update("UPDATE orders SET purchased_at = ? WHERE id = ? AND user_id = ?",
                purchasedAt, orderId, userId);
        }
    }

    public void createOrder(UUID id, UUID userId, String retailer, String orderReference, LocalDate purchasedAt) {
        jdbc.update("""
            INSERT INTO orders (id, user_id, retailer, order_reference, purchased_at)
            VALUES (?, ?, ?, ?, ?)
            """, id, userId, retailer, orderReference, purchasedAt);
    }

    public void createReturn(
        UUID id,
        UUID userId,
        UUID orderId,
        String itemName,
        String reason,
        LocalDate returnDeadline,
        BigDecimal refundAmount,
        String currency
    ) {
        jdbc.update("""
            INSERT INTO tracked_returns
                (id, user_id, order_id, item_name, status, reason, return_deadline,
                 refund_amount, currency)
            VALUES (?, ?, ?, ?, 'TO_RETURN', ?, ?, ?, ?)
            """, id, userId, orderId, itemName, reason, returnDeadline, refundAmount, currency);
    }

    public List<ReturnView> findAll(String email, ReturnStatus status, String retailer) {
        StringBuilder sql = new StringBuilder(RETURN_SELECT).append(" WHERE u.email = ?");
        List<Object> parameters = new ArrayList<>();
        parameters.add(email);
        if (status != null) {
            sql.append(" AND r.status = ?");
            parameters.add(status.name());
        }
        if (retailer != null && !retailer.isBlank()) {
            sql.append(" AND lower(o.retailer) = lower(?)");
            parameters.add(retailer.trim());
        }
        sql.append(" ORDER BY r.return_deadline ASC NULLS LAST, r.created_at DESC");
        return jdbc.query(sql.toString(), returnMapper(), parameters.toArray());
    }

    public Optional<ReturnView> findByOwner(String email, UUID id) {
        return jdbc.query(RETURN_SELECT + " WHERE u.email = ? AND r.id = ?",
            returnMapper(), email, id).stream().findFirst();
    }

    public List<ReturnEventView> findEvents(String email, UUID returnId) {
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
            email, returnId);
    }

    public int updateDetails(
        UUID userId,
        UUID returnId,
        long expectedVersion,
        String retailer,
        String orderReference,
        LocalDate purchasedAt,
        String itemName,
        String reason,
        LocalDate returnDeadline,
        BigDecimal refundAmount,
        String currency
    ) {
        int changed = jdbc.update("""
            UPDATE tracked_returns
            SET item_name = ?, reason = ?, return_deadline = ?, refund_amount = ?,
                currency = ?, version = version + 1
            WHERE id = ? AND user_id = ? AND version = ?
            """, itemName, reason, returnDeadline, refundAmount, currency,
            returnId, userId, expectedVersion);
        if (changed == 1) {
            jdbc.update("""
                UPDATE orders
                SET retailer = ?, order_reference = ?, purchased_at = ?
                WHERE id = (
                    SELECT order_id FROM tracked_returns WHERE id = ? AND user_id = ?
                ) AND user_id = ?
                """, retailer, orderReference, purchasedAt, returnId, userId, userId);
        }
        return changed;
    }

    public int updateStatus(UUID userId, UUID returnId, ReturnStatus status, long expectedVersion) {
        return jdbc.update("""
            UPDATE tracked_returns
            SET status = ?, version = version + 1, updated_at = now()
            WHERE id = ? AND user_id = ? AND version = ?
            """, status.name(), returnId, userId, expectedVersion);
    }

    public void addEvent(UUID userId, UUID returnId, String type, String note) {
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
            String trackingNumber = rs.getString("tracking_number");
            CarrierTrackingService.CarrierMatch carrier = carriers.identify(trackingNumber);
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
                rs.getTimestamp("updated_at").toInstant(),
                carrier.trackingNumber(), carrier.carrierName(), carrier.trackingUrl(), carrier.supported());
        };
    }
}
