package com.returnjar.service;

import com.returnjar.data.AccountRepository;
import com.returnjar.data.ImportRepository;
import com.returnjar.model.CreateReturnRequest;
import com.returnjar.model.DraftApprovalRequest;
import com.returnjar.model.ImportDraftView;
import com.returnjar.model.GmailMessageView;
import com.returnjar.model.ImportCandidate;
import com.returnjar.model.ImportView;
import com.returnjar.model.ReturnView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.UUID;

@Service
public class ImportService {
    private static final Logger log = LoggerFactory.getLogger(ImportService.class);
    private final AccountRepository accounts;
    private final ImportRepository imports;
    private final EmailParser parser;
    private final OcrService ocr;
    private final GmailClient gmail;
    private final ReturnService returns;

    public ImportService(
        AccountRepository accounts,
        ImportRepository imports,
        EmailParser parser,
        OcrService ocr,
        GmailClient gmail,
        ReturnService returns
    ) {
        this.accounts = accounts;
        this.imports = imports;
        this.parser = parser;
        this.ocr = ocr;
        this.gmail = gmail;
        this.returns = returns;
    }

    @Transactional
    public ImportView importPastedText(String email, String text) {
        if (text == null || text.isBlank() || text.length() > 25_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Text must contain between 1 and 25000 characters");
        }
        return createImport(email, "PASTE", sha256(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)),
            parser.parseText(text, null, null));
    }

    @Transactional
    public ImportView importEml(String email, byte[] raw) {
        if (raw.length == 0 || raw.length > 10 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email file must be between 1 byte and 10 MB");
        }
        EmailParser.ParsedMessage message = parseEmail(raw, HttpStatus.BAD_REQUEST);
        return createImport(email, "EML", safeMessageId(message.messageId(), raw), message.candidate());
    }

    @Transactional
    public ImportView importScreenshot(String email, byte[] image) {
        String text = ocr.readText(image);
        if (text.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "No readable text was found in the screenshot");
        }
        return createImport(email, "SCREENSHOT", sha256(image), parser.parseText(text, null, null));
    }

    public List<GmailMessageView> searchGmail(String accessToken, Integer requestedDays, String retailer) {
        int days = requestedDays == null ? 30 : requestedDays;
        if (days != 30 && days != 60) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gmail search supports 30 or 60 days");
        }
        validateGmailToken(accessToken);
        if (retailer == null || retailer.isBlank() || retailer.length() > 100
            || retailer.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid retailer");
        }
        return gmail.search(accessToken, days, retailer.trim()).stream()
            .map(message -> new GmailMessageView(message.id(), message.sender(), message.subject(),
                message.snippet(), message.dateHeader(), message.receivedAt()))
            .toList();
    }

    @Transactional
    public List<ImportView> importSelectedGmail(String email, String accessToken, List<String> messageIds) {
        validateGmailToken(accessToken);
        return gmail.fetchSelected(accessToken, messageIds).stream()
            .map(message -> {
                EmailParser.ParsedMessage parsed = parseEmail(message.raw(), HttpStatus.BAD_GATEWAY);
                if (!parsed.returnRelated()
                    || (parsed.candidate().itemName() == null
                        && parsed.candidate().orderReference() == null
                        && parsed.candidate().returnDeadline() == null)) {
                    throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY, "Selected email does not contain recognizable return details");
                }
                return createImport(email, "GMAIL", message.id(), parsed.candidate());
            })
            .toList();
    }

    @Transactional
    public ReturnView importForwarded(String alias, byte[] raw) {
        log.info("Forwarded email import started: route=private-alias, bodyBytes={}", raw == null ? 0 : raw.length);
        EmailParser.ParsedMessage message = parseEmail(raw, HttpStatus.BAD_REQUEST);
        log.info("Forwarded email parsed: route=private-alias, returnRelated={}, orderRelated={}, retailerPresent={}, itemPresent={}, orderReferencePresent={}, deadlinePresent={}, statusPresent={}",
            message.returnRelated(), message.orderRelated(),
            message.candidate().retailer() != null && !message.candidate().retailer().isBlank(),
            message.candidate().itemName() != null && !message.candidate().itemName().isBlank(),
            message.candidate().orderReference() != null && !message.candidate().orderReference().isBlank(),
            message.candidate().returnDeadline() != null, message.candidate().detectedStatus() != null);
        if (!(message.returnRelated() || message.orderRelated())) {
            log.warn("Inbound email rejected: reason=unrelated_message");
            throw new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY, "Forwarded email is not order- or return-related");
        }
        AccountRepository.AccountProfile account = accounts.findByInboxAlias(alias)
            .orElseThrow(() -> {
                log.warn("Forwarded email account lookup failed: route=private-alias, reason=alias_not_found");
                return new ResponseStatusException(HttpStatus.NOT_FOUND, "Inbox alias not found");
            });
        log.info("Forwarded email account resolved: route=private-alias");
        return createForwardedReturn(account.email(), message.candidate());
    }

    @Transactional
    public ReturnView importForwardedFromSender(String senderEmail, byte[] raw) {
        log.info("Forwarded email import started: route=shared, bodyBytes={}", raw == null ? 0 : raw.length);
        EmailParser.ParsedMessage message = parseEmail(raw, HttpStatus.BAD_REQUEST);
        log.info("Forwarded email parsed: route=shared, returnRelated={}, orderRelated={}, retailerPresent={}, itemPresent={}, orderReferencePresent={}, deadlinePresent={}, statusPresent={}",
            message.returnRelated(), message.orderRelated(),
            message.candidate().retailer() != null && !message.candidate().retailer().isBlank(),
            message.candidate().itemName() != null && !message.candidate().itemName().isBlank(),
            message.candidate().orderReference() != null && !message.candidate().orderReference().isBlank(),
            message.candidate().returnDeadline() != null, message.candidate().detectedStatus() != null);
        if (!(message.returnRelated() || message.orderRelated())) {
            log.warn("Inbound email rejected: reason=unrelated_message");
            throw new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY, "Forwarded email is not order- or return-related");
        }
        AccountRepository.AccountProfile account = accounts.findProfileByEmail(senderEmail.trim().toLowerCase(java.util.Locale.ROOT))
            .orElseThrow(() -> {
                log.warn("Forwarded email account lookup failed: route=shared, reason=sender_not_registered");
                return new ResponseStatusException(HttpStatus.NOT_FOUND, "Forwarding sender is not a ReturnJar account");
            });
        log.info("Forwarded email account resolved: route=shared");
        return createForwardedReturn(account.email(), message.candidate());
    }

    private ReturnView createForwardedReturn(String email, ImportCandidate candidate) {
        if (candidate.retailer() == null || candidate.retailer().isBlank()
            || ((candidate.itemName() == null || candidate.itemName().isBlank())
                && (candidate.orderReference() == null || candidate.orderReference().isBlank()))) {
            log.warn("Inbound email rejected: reason=insufficient_order_details, retailerPresent={}, itemPresent={}, orderReferencePresent={}",
                candidate.retailer() != null && !candidate.retailer().isBlank(),
                candidate.itemName() != null && !candidate.itemName().isBlank(),
                candidate.orderReference() != null && !candidate.orderReference().isBlank());
            throw new ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "ReturnJar could not identify the retailer and order item. Add the order manually if needed.");
        }
        CreateReturnRequest request = new CreateReturnRequest(
            candidate.retailer(), candidate.itemName(), candidate.orderReference(),
            null, candidate.returnDeadline(), null, candidate.refundAmount(), candidate.currency());
        log.info("Forwarded email return creation started: retailerPresent={}, itemPresent={}, orderReferencePresent={}, deadlinePresent={}, statusPresent={}",
            candidate.retailer() != null && !candidate.retailer().isBlank(),
            candidate.itemName() != null && !candidate.itemName().isBlank(),
            candidate.orderReference() != null && !candidate.orderReference().isBlank(),
            candidate.returnDeadline() != null, candidate.detectedStatus() != null);
        ReturnView saved = returns.create(email, request);
        if (candidate.detectedStatus() != null) {
            saved = returns.applyImportedStatus(email, saved.id(), candidate.detectedStatus());
        }
        log.info("Forwarded email return saved successfully");
        return saved;
    }

    public List<ImportView> list(String email) {
        return imports.findIdsForOwner(email).stream().map(id -> get(email, id)).toList();
    }

    public ImportView get(String email, UUID importId) {
        return imports.findByOwner(email, importId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Import not found"));
    }

    @Transactional
    public ImportView approve(
        String email, UUID importId, UUID itemId, DraftApprovalRequest request
    ) {
        ImportDraftView draft = imports.findDraftForUpdate(email, importId, itemId)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Import draft not found"));
        if (!"REVIEW".equals(draft.reviewState()) || draft.version() != request.expectedVersion()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft changed; reload and try again");
        }

        String retailer = choose(request.retailer(), draft.retailer());
        String itemName = choose(request.itemName(), draft.itemName());
        String orderReference = choose(request.orderReference(), draft.orderReference());
        if (retailer == null || retailer.isBlank()
            || (itemName == null || itemName.isBlank()) && (orderReference == null || orderReference.isBlank())) {
            throw new ResponseStatusException(
                HttpStatus.BAD_REQUEST, "Retailer and an item name or order reference are required for approval");
        }
        BigDecimal amount = request.refundAmount() == null ? draft.refundAmount() : request.refundAmount();
        String currency = choose(request.currency(), draft.currency());
        CreateReturnRequest createRequest = new CreateReturnRequest(
            retailer,
            itemName,
            orderReference,
            request.purchasedAt(),
            request.returnDeadline() == null ? draft.returnDeadline() : request.returnDeadline(),
            request.reason(),
            amount,
            currency);

        ReturnView created = returns.create(email, createRequest);
        if (draft.detectedStatus() != null) {
            created = returns.applyImportedStatus(email, created.id(), draft.detectedStatus());
        }
        if (imports.approveDraft(importId, itemId, request.expectedVersion(), created.id()) != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft changed; reload and try again");
        }
        imports.refreshStatus(importId);
        return get(email, importId);
    }

    @Transactional
    public ImportView reject(String email, UUID importId, UUID itemId, long expectedVersion) {
        if (imports.rejectDraft(email, importId, itemId, expectedVersion) != 1) {
            get(email, importId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Import draft changed; reload and try again");
        }
        imports.refreshStatus(importId);
        return get(email, importId);
    }

    private ImportView createImport(
        String email, String source, String sourceKey, ImportCandidate candidate
    ) {
        UUID userId = accounts.findIdByEmail(email)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        ImportRepository.CreatedImport created = imports.createOrGet(userId, source, sourceKey);
        if (created.created()) {
            imports.addDraft(created.id(), userId, candidate);
        }
        return get(email, created.id());
    }

    private EmailParser.ParsedMessage parseEmail(byte[] raw, HttpStatus invalidInputStatus) {
        log.info("Email MIME parsing started: bodyBytes={}", raw == null ? 0 : raw.length);
        try {
            EmailParser.ParsedMessage parsed = parser.parseEmail(raw);
            log.info("Email MIME parsing succeeded: returnRelated={}, orderRelated={}, messageIdPresent={}, senderPresent={}, subjectPresent={}",
                parsed.returnRelated(), parsed.orderRelated(),
                parsed.messageId() != null && !parsed.messageId().isBlank(),
                parsed.sender() != null && !parsed.sender().isBlank(),
                parsed.subject() != null && !parsed.subject().isBlank());
            return parsed;
        } catch (IllegalArgumentException exception) {
            log.warn("Inbound email rejected: reason=mime_parse_failure, bodyBytes={}, exceptionType={}",
                raw == null ? 0 : raw.length,
                exception.getCause() == null ? exception.getClass().getSimpleName()
                    : exception.getCause().getClass().getSimpleName(),
                exception);
            throw new ResponseStatusException(invalidInputStatus, "The email could not be parsed");
        }
    }

    private static void validateGmailToken(String accessToken) {
        if (accessToken == null || accessToken.isBlank() || accessToken.length() > 4096) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid Gmail access token is required");
        }
    }

    private static String safeMessageId(String messageId, byte[] raw) {
        return messageId == null || messageId.length() > 320 ? sha256(raw) : messageId;
    }

    private static String sha256(byte[] value) {
        try {
            return java.util.HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("Message deduplication is unavailable", exception);
        }
    }

    private static String choose(String preferred, String fallback) {
        return preferred == null || preferred.isBlank() ? fallback : preferred.trim();
    }
}
