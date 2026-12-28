package com.returnjar.service;

import org.junit.jupiter.api.Test;
import com.returnjar.model.ImportCandidate;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class EmailParserTest {
    private final EmailParser parser = new EmailParser();

    @Test
    void parsesReturnDetailsFromConfirmationText() {
        ImportCandidate candidate = parser.parseText("""
            Retailer: Northwind
            Item: Winter jacket
            Order number: RJ-12345
            Return by: May 30, 2026
            Refund amount: $129.00
            """, null, null);

        assertEquals("Northwind", candidate.retailer());
        assertEquals("Winter jacket", candidate.itemName());
        assertEquals("RJ-12345", candidate.orderReference());
        assertEquals(LocalDate.of(2026, 5, 30), candidate.returnDeadline());
        assertEquals(new BigDecimal("129.00"), candidate.refundAmount());
        assertEquals(1.0, candidate.confidence());
    }

    @Test
    void leavesUncertainDeadlineEmptyForShopperReview() {
        ImportCandidate candidate = parser.parseText(
            "Item: Winter jacket\nPlease return this soon.", "noreply@amazon.com", null);

        assertEquals("Amazon", candidate.retailer());
        assertEquals("Winter jacket", candidate.itemName());
        assertNull(candidate.returnDeadline());
        assertEquals(0.5, candidate.confidence());
    }

    @Test
    void detectsKnownRetailerInScreenshotTextWithoutExplicitRetailerLabel() {
        ImportCandidate candidate = parser.parseText(
            "Your Target order is ready\nItem: Storage bins\nOrder number: TG-12345", null, null);

        assertEquals("Target", candidate.retailer());
        assertEquals("Storage bins", candidate.itemName());
    }

    @Test
    void parsesTextFromEmlWithoutPersistingRawMessage() {
        byte[] raw = """
            From: returns@northwind.example
            Subject: Return confirmation
            Message-ID: <message-1@example>
            Content-Type: text/plain; charset=UTF-8

            Item: Winter jacket
            Return by: 2026-06-01
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        EmailParser.ParsedMessage message = parser.parseEmail(raw);

        assertEquals("<message-1@example>", message.messageId());
        org.junit.jupiter.api.Assertions.assertTrue(message.returnRelated());
        assertEquals("Winter jacket", message.candidate().itemName());
        assertEquals(LocalDate.of(2026, 6, 1), message.candidate().returnDeadline());
    }

    @Test
    void extractsOrderDetailsFromHtmlOnlyRetailerEmail() {
        byte[] raw = """
            From: orders@amazon.com
            Subject: Your order confirmation
            MIME-Version: 1.0
            Content-Type: text/html; charset=UTF-8

            <html><body><h1>Order confirmation</h1>
            <p>Item: Wireless headphones</p><p>Order number: 12345</p>
            </body></html>
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        EmailParser.ParsedMessage message = parser.parseEmail(raw);

        org.junit.jupiter.api.Assertions.assertTrue(message.orderRelated());
        assertEquals("Wireless headphones", message.candidate().itemName());
        assertEquals("12345", message.candidate().orderReference());
    }

    @Test
    void extractsContentFromNestedForwardedRfc822Message() {
        byte[] raw = """
            From: shopper@example.com
            Subject: Fwd: Your order confirmation
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="outer"

            --outer
            Content-Type: text/plain; charset=UTF-8

            Forwarded message:
            --outer
            Content-Type: message/rfc822

            From: orders@amazon.com
            Subject: Your order confirmation
            MIME-Version: 1.0
            Content-Type: text/plain; charset=UTF-8

            Item: Wireless headphones
            Order number: 12345
            --outer--
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        EmailParser.ParsedMessage message = parser.parseEmail(raw);

        org.junit.jupiter.api.Assertions.assertTrue(message.orderRelated());
        assertEquals("Amazon", message.candidate().retailer());
        assertEquals("Wireless headphones", message.candidate().itemName());
        assertEquals("12345", message.candidate().orderReference());
    }

    @Test
    void marksUnrelatedEmailAsIneligibleForGmailImport() {
        byte[] raw = """
            From: updates@northwind.example
            Subject: Your account settings changed
            Content-Type: text/plain; charset=UTF-8

            Your profile preferences were updated.
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        EmailParser.ParsedMessage message = parser.parseEmail(raw);

        org.junit.jupiter.api.Assertions.assertFalse(message.returnRelated());
    }


    @Test
    void detectsReturnInTransitAsRefundPendingProgress() {
        ImportCandidate candidate = parser.parseText(
            "Your return has been shipped. Item: Winter jacket", "returns@amazon.com", null);
        assertEquals(com.returnjar.model.ReturnStatus.REFUND_PENDING, candidate.detectedStatus());
    }

    @Test
    void detectsRefundIssuedAsCompletedProgress() {
        ImportCandidate candidate = parser.parseText(
            "Your refund has been issued. Item: Winter jacket", "refunds@amazon.com", null);
        assertEquals(com.returnjar.model.ReturnStatus.COMPLETED, candidate.detectedStatus());
    }

    @Test
    void leavesStatusUnchangedWhenEmailDoesNotContainProgressEvidence() {
        ImportCandidate candidate = parser.parseText(
            "Your order has shipped. Item: Winter jacket", "orders@amazon.com", null);
        assertNull(candidate.detectedStatus());
    }


    @Test
    void extractsOrderDetailsFromForwardedEmlAttachment() {
        byte[] raw = """
            From: shopper@example.com
            Subject: Fwd: Your order confirmation
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="outer"

            --outer
            Content-Type: text/plain; charset=UTF-8

            Forwarded message attached.
            --outer
            Content-Type: application/octet-stream; name="forwarded-order.eml"
            Content-Disposition: attachment; filename="forwarded-order.eml"
            Content-Transfer-Encoding: 7bit

            From: orders@amazon.com
            Subject: Your order confirmation
            MIME-Version: 1.0
            Content-Type: text/plain; charset=UTF-8

            Retailer: Amazon
            Item: Wireless headphones
            Order number: 12345
            --outer--
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        EmailParser.ParsedMessage message = parser.parseEmail(raw);

        org.junit.jupiter.api.Assertions.assertTrue(message.orderRelated());
        assertEquals("Amazon", message.candidate().retailer());
        assertEquals("Wireless headphones", message.candidate().itemName());
        assertEquals("12345", message.candidate().orderReference());
    }


    @Test
    void extractsRealisticAmazonReturnDetailsFromForwardedEmlWithoutGuessingDeadlineYear() {
        byte[] raw = """
            From: shopper@example.com
            Subject: Fwd: Your Amazon.com return confirmation
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="outer"

            --outer
            Content-Type: text/plain; charset=UTF-8

            Forwarded message attached.
            --outer
            Content-Type: application/octet-stream; name="amazon-return.eml"
            Content-Disposition: attachment; filename="amazon-return.eml"
            Content-Transfer-Encoding: 7bit

            From: returns@amazon.com
            Subject: Your Amazon.com return confirmation
            MIME-Version: 1.0
            Content-Type: text/plain; charset=UTF-8

            Your return is authorized.
            Item: Brilliant Oral Care Baby Toothbrush
            Order number: 112-0000000-0000000
            Return by: February 1
            Drop off at: UPS Store
            Return reason: Incorrect Size
            Refund expected within 24 hours after drop-off.
            --outer--
            """.getBytes(java.nio.charset.StandardCharsets.UTF_8);

        EmailParser.ParsedMessage message = parser.parseEmail(raw);

        org.junit.jupiter.api.Assertions.assertTrue(message.returnRelated());
        assertEquals("Amazon", message.candidate().retailer());
        assertEquals("Brilliant Oral Care Baby Toothbrush", message.candidate().itemName());
        assertEquals("112-0000000-0000000", message.candidate().orderReference());
        // The source omits a year; keep the deadline for shopper review rather than guessing one.
        assertNull(message.candidate().returnDeadline());
    }

}
