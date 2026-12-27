package com.returnjar.rest;

import com.returnjar.model.DraftApprovalRequest;
import com.returnjar.model.GmailMessageView;
import com.returnjar.model.ImportView;
import com.returnjar.service.ImportService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Validated
@RestController
@RequestMapping("/api/imports")
public class ImportController {
    private final ImportService imports;

    public ImportController(ImportService imports) {
        this.imports = imports;
    }

    @PostMapping("/paste")
    public ImportView paste(Authentication authentication, @Valid @RequestBody PasteRequest request) {
        return imports.importPastedText(authentication.getName(), request.text());
    }

    @PostMapping("/eml")
    public ImportView eml(Authentication authentication, @RequestParam("file") MultipartFile file) {
        return imports.importEml(authentication.getName(), readFile(file));
    }

    @PostMapping("/screenshots")
    public ImportView screenshot(Authentication authentication, @RequestParam("file") MultipartFile file) {
        return imports.importScreenshot(authentication.getName(), readFile(file));
    }

    @GetMapping("/gmail/search")
    public List<GmailMessageView> searchGmail(
        @RequestHeader("X-Gmail-Access-Token") String accessToken,
        @RequestParam(required = false) Integer days,
        @RequestParam @NotBlank @Size(max = 100) String retailer
    ) {
        return imports.searchGmail(accessToken, days, retailer);
    }

    @PostMapping("/gmail/import")
    public List<ImportView> importGmail(
        Authentication authentication,
        @RequestHeader("X-Gmail-Access-Token") String accessToken,
        @Valid @RequestBody GmailImportRequest request
    ) {
        return imports.importSelectedGmail(authentication.getName(), accessToken, request.messageIds());
    }

    @GetMapping
    public List<ImportView> list(Authentication authentication) {
        return imports.list(authentication.getName());
    }

    @GetMapping("/{id}")
    public ImportView get(Authentication authentication, @PathVariable UUID id) {
        return imports.get(authentication.getName(), id);
    }

    @PostMapping("/{id}/items/{itemId}/approve")
    public ImportView approve(
        Authentication authentication,
        @PathVariable UUID id,
        @PathVariable UUID itemId,
        @Valid @RequestBody DraftApprovalRequest request
    ) {
        return imports.approve(authentication.getName(), id, itemId, request);
    }

    @PatchMapping("/{id}/items/{itemId}/reject")
    public ImportView reject(
        Authentication authentication,
        @PathVariable UUID id,
        @PathVariable UUID itemId,
        @RequestParam long expectedVersion
    ) {
        if (expectedVersion < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "expectedVersion must be non-negative");
        }
        return imports.reject(authentication.getName(), id, itemId, expectedVersion);
    }

    private static byte[] readFile(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File must be between 1 byte and 10 MB");
        }
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file could not be read");
        }
    }

    public record PasteRequest(@NotBlank @Size(max = 25_000) String text) {}
    public record GmailImportRequest(@Size(min = 1, max = 50) List<@NotBlank @Size(max = 200) String> messageIds) {}
}
