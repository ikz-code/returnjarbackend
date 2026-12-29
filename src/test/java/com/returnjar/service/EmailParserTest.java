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
    void detectsTargetReturnDropOffConfirmationFromSubjectAndMatchesOrderReference() {
        ImportCandidate candidate = parser.parseText(
            "Order number: TGT-849201735",
            "returns@target.com",
            "Return Drop-Off Confirmation – Order");

        assertEquals("Target", candidate.retailer());
        assertEquals("TGT-849201735", candidate.orderReference());
        assertEquals(com.returnjar.model.ReturnStatus.REFUND_PENDING, candidate.detectedStatus());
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


    @Test
    void extractsReturnDetailsAcrossOneHundredRetailerDomainAndWordingCombinations() {
        String[][] retailers = {
            {"Amazon", "returns.amazon.com"},
            {"Walmart", "email.walmart.com"},
            {"Target", "orders.target.com"},
            {"Best Buy", "bestbuy.com"},
            {"Costco", "customerservice.costco.com"},
            {"Nike", "notifications.nike.com"},
            {"Sephora", "mail.sephora.com"},
            {"Chewy", "orders.chewy.com"},
            {"Wayfair", "e.wayfair.com"},
            {"Home Depot", "order.homedepot.com"}
        };
        String[] itemLabels = {"Item", "Item name", "Product", "Item"};
        String[] orderLabels = {"Order number", "Order No.", "Order #", "Order number"};
        String[] deadlineLabels = {"Return by", "Return deadline", "Must be returned by", "Drop off by"};
        int cases = 0;

        for (String[] retailer : retailers) {
            for (int wording = 0; wording < 10; wording++) {
                String sender = "returns+" + wording + "@" + (wording % 2 == 0 ? "mail." : "") + retailer[1];
                String item = "Test product " + retailer[0].replace(" ", "") + " " + wording;
                String order = "RJ" + retailer[0].replaceAll("[^A-Za-z]", "").toUpperCase()
                    + String.format("%02d", wording);
                String text = itemLabels[wording % itemLabels.length] + ": " + item + "\n"
                    + orderLabels[wording % orderLabels.length] + ": " + order + "\n"
                    + deadlineLabels[wording % deadlineLabels.length] + ": 2027-01-"
                    + String.format("%02d", wording + 1) + "\n"
                    + "Your return has been authorized.";

                ImportCandidate candidate = parser.parseText(text, sender, "Return authorization");

                assertEquals(retailer[0], candidate.retailer(),
                    "retailer mismatch for sender " + sender + " (case " + cases + ")");
                assertEquals(item, candidate.itemName(), "item mismatch for " + sender + " (case " + cases + ")");
                assertEquals(order, candidate.orderReference(), "order mismatch for " + sender + " (case " + cases + ")");
                assertEquals(LocalDate.of(2027, 1, wording + 1), candidate.returnDeadline(),
                    "deadline mismatch for " + sender + " (case " + cases + ")");
                cases++;
            }
        }
        assertEquals(100, cases, "the domain and wording matrix must execute exactly 100 cases");
    }

}
