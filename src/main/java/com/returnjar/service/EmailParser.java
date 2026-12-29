package com.returnjar.service;

import com.returnjar.model.ImportCandidate;
import com.returnjar.model.ReturnStatus;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.io.StringReader;
import javax.swing.text.html.HTMLEditorKit;
import javax.swing.text.html.HTML;
import javax.swing.text.html.parser.ParserDelegator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class EmailParser {
    private static final Pattern RETAILER = Pattern.compile("(?im)^\\s*retailer\\s*:\\s*(.{1,160})\\s*$");
    private static final List<String> KNOWN_RETAILERS = List.of(
        "Amazon",
        "Walmart",
        "eBay",
        "Target",
        "Best Buy",
        "Costco",
        "Sam's Club",
        "Home Depot",
        "Lowe's",
        "Macy's",
        "Kohl's",
        "Nordstrom",
        "Nordstrom Rack",
        "TJ Maxx",
        "Marshalls",
        "Ross",
        "Burlington",
        "JCPenney",
        "Dillard's",
        "Neiman Marcus",
        "Saks Fifth Avenue",
        "Bloomingdale's",
        "Gap",
        "Old Navy",
        "Banana Republic",
        "Athleta",
        "Nike",
        "Adidas",
        "Foot Locker",
        "Dick's Sporting Goods",
        "REI",
        "Patagonia",
        "Lululemon",
        "Sephora",
        "Ulta Beauty",
        "Bath & Body Works",
        "Victoria's Secret",
        "IKEA",
        "Wayfair",
        "Chewy",
        "Petco",
        "PetSmart",
        "Etsy",
        "Temu",
        "Shein",
        "AliExpress",
        "Apple",
        "Samsung",
        "Dell",
        "HP"
    );
    private static final Pattern ITEM = Pattern.compile("(?im)^\\s*(?:item|item name|product)\\s*:\\s*(.{1,240})\\s*$");
    private static final Pattern ORDER = Pattern.compile(
        "(?i)\\b(?:order\\s+(?:number|no\\.?)|order\\s*#)\\s*[:#-]?\\s*([A-Z0-9][A-Z0-9-]{4,39})\\b");
    private static final Pattern DEADLINE = Pattern.compile(
        "(?i)\\b(?:return deadline|return by|must be returned by|drop off by)\\s*[:\\-]?\\s*" +
            "([A-Z]{3,9}\\s+\\d{1,2},?\\s+\\d{4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{2,4})");
    private static final Pattern AMOUNT = Pattern.compile("(?<![A-Z\\w])\\$\\s*(\\d{1,7}(?:,\\d{3})*(?:\\.\\d{2})?)");
    private static final Pattern RETURN_CONTEXT = Pattern.compile("(?i)\\b(return|refund|exchange|rma)\\b");
    private static final Pattern ORDER_CONTEXT = Pattern.compile(
        "(?i)\\b(order confirmation|order receipt|purchase confirmation|your order|order number|order #)\\b");
    private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
        DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.US),
        DateTimeFormatter.ofPattern("MMMM d uuuu", Locale.US),
        DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.US),
        DateTimeFormatter.ofPattern("MMM d uuuu", Locale.US),
        DateTimeFormatter.ISO_LOCAL_DATE,
        DateTimeFormatter.ofPattern("M/d/uuuu", Locale.US),
        DateTimeFormatter.ofPattern("M/d/uu", Locale.US)
    );

    public ParsedMessage parseEmail(byte[] raw) {
        try {
            MimeMessage message = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(raw));
            String sender = message.getFrom() == null || message.getFrom().length == 0
                ? null : message.getFrom()[0].toString();
            String originalSender = findOriginalRetailerSender(message);
            if (originalSender != null) {
                sender = originalSender;
            }
            String subject = message.getSubject();
            String body = extractText(message);
            String content = ((subject == null ? "" : subject) + "\n" + body);
            boolean returnRelated = RETURN_CONTEXT.matcher(content).find();
            boolean orderRelated = ORDER_CONTEXT.matcher(content).find();
            return new ParsedMessage(
                parseText(body, sender, subject), message.getMessageID(), sender, subject, returnRelated, orderRelated);
        } catch (MessagingException | IOException exception) {
            throw new IllegalArgumentException("The email could not be parsed", exception);
        }
    }

    public ImportCandidate parseText(String text, String sender, String subject) {
        String content = ((subject == null ? "" : subject) + "\n" + (text == null ? "" : text)).trim();
        String retailer = match(RETAILER, content);
        if (retailer == null) {
            retailer = retailerFromSender(sender);
        }
        if (retailer == null) {
            retailer = retailerFromContent(content);
        }
        String item = match(ITEM, content);
        String orderReference = match(ORDER, content);
        LocalDate deadline = parseDate(match(DEADLINE, content));
        Matcher amountMatcher = AMOUNT.matcher(content);
        BigDecimal amount = amountMatcher.find()
            ? new BigDecimal(amountMatcher.group(1).replace(",", "")) : null;
        int fieldsFound = 0;
        fieldsFound += retailer == null ? 0 : 1;
        fieldsFound += item == null ? 0 : 1;
        fieldsFound += orderReference == null ? 0 : 1;
        fieldsFound += deadline == null ? 0 : 1;
        return new ImportCandidate(retailer, item, orderReference, deadline, amount, "USD", fieldsFound / 4.0, detectStatus(content));
    }

    private String extractText(Part part) throws MessagingException, IOException {
        if (part.isMimeType("text/plain")) {
            Object content = part.getContent();
            return content instanceof String text ? text : "";
        }
        if (part.isMimeType("text/html")) {
            Object content = part.getContent();
            return content instanceof String html ? htmlToText(html) : "";
        }
        if (part.isMimeType("message/rfc822")) {
            Object content = part.getContent();
            if (content instanceof Part nested) {
                return extractText(nested);
            }
            if (content instanceof Message[] messages) {
                StringBuilder nestedText = new StringBuilder();
                for (Message message : messages) {
                    nestedText.append(extractText(message)).append('\n');
                }
                return nestedText.toString();
            }
            try (java.io.InputStream input = part.getInputStream()) {
                return extractText(new MimeMessage(Session.getInstance(new Properties()), input));
            }
        }
        if (isForwardedEmlAttachment(part)) {
            try (java.io.InputStream input = part.getInputStream()) {
                return extractText(new MimeMessage(Session.getInstance(new Properties()), input));
            }
        }
        if (part.isMimeType("multipart/*")) {
            Object content = part.getContent();
            if (!(content instanceof Multipart multipart)) {
                return "";
            }
            StringBuilder plainText = new StringBuilder();
            StringBuilder htmlText = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                Part bodyPart = multipart.getBodyPart(i);
                try {
                    if (bodyPart.isMimeType("text/plain")) {
                        plainText.append(extractText(bodyPart)).append('\n');
                    } else if (bodyPart.isMimeType("text/html")) {
                        htmlText.append(extractText(bodyPart)).append('\n');
                    } else if (bodyPart.isMimeType("multipart/*") || bodyPart.isMimeType("message/rfc822")
                        || isForwardedEmlAttachment(bodyPart)) {
                        String nested = extractText(bodyPart);
                        if (!nested.isBlank()) {
                            plainText.append(nested).append('\n');
                        }
                    }
                } catch (MessagingException | IOException exception) {
                    // A malformed optional attachment must not discard readable order details
                    // from the rest of the forwarded message.
                    if (bodyPart.getFileName() == null) {
                        throw exception;
                    }
                }
            }
            return plainText.toString().isBlank() ? htmlText.toString() : plainText.toString();
        }
        return "";
    }

    private static boolean isForwardedEmlAttachment(Part part) throws MessagingException {
        String fileName = part.getFileName();
        return fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".eml");
    }

    private static String htmlToText(String html) throws IOException {
        StringBuilder text = new StringBuilder();
        new ParserDelegator().parse(new StringReader(html), new HTMLEditorKit.ParserCallback() {
            @Override
            public void handleText(char[] data, int position) {
                text.append(data).append(' ');
            }

            @Override
            public void handleStartTag(HTML.Tag tag, javax.swing.text.MutableAttributeSet attributes, int position) {
                if (isBlockTag(tag)) {
                    text.append('\n');
                }
            }

            @Override
            public void handleSimpleTag(HTML.Tag tag, javax.swing.text.MutableAttributeSet attributes, int position) {
                if (tag == HTML.Tag.BR || tag == HTML.Tag.HR) {
                    text.append('\n');
                }
            }

            @Override
            public void handleEndTag(HTML.Tag tag, int position) {
                if (isBlockTag(tag)) {
                    text.append('\n');
                }
            }

            private boolean isBlockTag(HTML.Tag tag) {
                return tag == HTML.Tag.P || tag == HTML.Tag.DIV || tag == HTML.Tag.LI
                    || tag == HTML.Tag.TR || tag == HTML.Tag.H1 || tag == HTML.Tag.H2
                    || tag == HTML.Tag.H3 || tag == HTML.Tag.H4 || tag == HTML.Tag.H5
                    || tag == HTML.Tag.H6 || tag == HTML.Tag.UL || tag == HTML.Tag.OL;
            }
        }, true);
        return text.toString().replaceAll("[ \\t]+", " ").replaceAll(" *\\n *", "\n").trim();
    }

    private static ReturnStatus detectStatus(String content) {
        String normalized = content.toLowerCase(Locale.ROOT);
        if (Pattern.compile("\\b(refund (?:has been )?(?:issued|sent|completed)|refund processed|money (?:has been )?refunded)\\b")
            .matcher(normalized).find()) {
            return ReturnStatus.COMPLETED;
        }
        if (Pattern.compile("\\b(return\\s+drop[\\s-]?off\\s+confirmation|drop[\\s-]?off\\s+confirmation|return (?:has been )?(?:dropped off|handed over)|return (?:has been )?shipped|return in transit|return received|refund (?:is )?processing|refund initiated|refund pending)\\b")
            .matcher(normalized).find()) {
            return ReturnStatus.REFUND_PENDING;
        }
        return null;
    }

    private static String match(Pattern pattern, String text) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).trim() : null;
    }

    private static LocalDate parseDate(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.replaceAll("(?i)(\\d{1,2}),\\s+(\\d{4})", "$1, $2").trim();
        for (DateTimeFormatter formatter : DATE_FORMATS) {
            try {
                return LocalDate.parse(normalized, formatter);
            } catch (DateTimeParseException ignored) {
                // Try the next explicit format.
            }
        }
        return null;
    }

    private static String retailerFromContent(String content) {
        for (String retailer : KNOWN_RETAILERS) {
            Pattern name = Pattern.compile(
                "(?i)(?<![\\p{L}\\p{N}])" + Pattern.quote(retailer) + "(?![\\p{L}\\p{N}])");
            if (name.matcher(content).find()) {
                return retailer;
            }
        }
        return null;
    }

    private static String retailerFromSender(String sender) {
        if (sender == null) {
            return null;
        }
        Matcher address = Pattern.compile("@([A-Za-z0-9.-]+)").matcher(sender);
        if (!address.find()) {
            return null;
        }
        String domain = address.group(1).toLowerCase(Locale.ROOT);
        String normalizedDomain = domain.replaceAll("[^a-z0-9]", "");
        for (String retailer : KNOWN_RETAILERS) {
            String normalizedRetailer = retailer.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (normalizedDomain.contains(normalizedRetailer)) {
                return retailer;
            }
        }
        return null;
    }

    private static String findOriginalRetailerSender(Part part) throws MessagingException, IOException {
        if (part.isMimeType("message/rfc822")) {
            Object content = part.getContent();
            if (content instanceof Part nested) {
                String sender = senderIfKnownRetailer(nested);
                if (sender != null) {
                    return sender;
                }
                return findOriginalRetailerSender(nested);
            }
            if (content instanceof Message[] messages) {
                for (Message nested : messages) {
                    String sender = senderIfKnownRetailer(nested);
                    if (sender != null) {
                        return sender;
                    }
                    String deeper = findOriginalRetailerSender(nested);
                    if (deeper != null) {
                        return deeper;
                    }
                }
            }
        }
        if (part.isMimeType("multipart/*")) {
            Object content = part.getContent();
            if (content instanceof Multipart multipart) {
                for (int i = 0; i < multipart.getCount(); i++) {
                    Part child = multipart.getBodyPart(i);
                    if (isForwardedEmlAttachment(child) || child.isMimeType("message/rfc822")
                        || child.isMimeType("multipart/*")) {
                        if (isForwardedEmlAttachment(child)) {
                            try (java.io.InputStream input = child.getInputStream()) {
                                MimeMessage nested = new MimeMessage(Session.getInstance(new Properties()), input);
                                String sender = senderIfKnownRetailer(nested);
                                if (sender != null) {
                                    return sender;
                                }
                                String deeper = findOriginalRetailerSender(nested);
                                if (deeper != null) {
                                    return deeper;
                                }
                            } catch (MessagingException | IOException ignored) {
                                // Ignore malformed optional attachments; text extraction handles them separately.
                            }
                        } else {
                            String sender = findOriginalRetailerSender(child);
                            if (sender != null) {
                                return sender;
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    private static String senderIfKnownRetailer(Part message) throws MessagingException {
        if (!(message instanceof Message mailMessage)) {
            return null;
        }
        jakarta.mail.Address[] from = mailMessage.getFrom();
        if (from == null || from.length == 0) {
            return null;
        }
        String sender = from[0].toString();
        return retailerFromSender(sender) == null ? null : sender;
    }

    public record ParsedMessage(
        ImportCandidate candidate, String messageId, String sender, String subject,
        boolean returnRelated, boolean orderRelated
    ) {}
}
