package com.nxin.agenticorcha.console.api.v1.platform.audit;

import com.nxin.agenticorcha.console.api.v1.platform.audit.service.AuditExportService;
import com.nxin.agenticorcha.console.common.error.BizException;
import com.nxin.agenticorcha.console.common.error.ErrorCode;
import com.nxin.agenticorcha.console.common.principal.UserPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.time.Instant;

/**
 * Phase 6 platform-export surface. Streams audit log exports in CSV or
 * JSON. {@link StreamingResponseBody} + JDBC {@code setFetchSize(200)}
 * keeps memory bounded regardless of row count.
 */
@RestController
@RequestMapping("/api/v1/audit/export")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class AuditExportController {

    private final AuditExportService auditExportService;

    @GetMapping
    public ResponseEntity<StreamingResponseBody> export(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "format", required = false, defaultValue = "csv") String format) {
        String normalized = format == null ? "csv" : format.trim().toLowerCase();
        StreamingResponseBody body;
        MediaType contentType;
        String filename;
        switch (normalized) {
            case "csv" -> {
                body = auditExportService.streamCsv(principal);
                contentType = MediaType.parseMediaType("text/csv; charset=utf-8");
                filename = "audit-logs-" + Instant.now().toString() + ".csv";
            }
            case "json" -> {
                body = auditExportService.streamJson(principal);
                contentType = MediaType.APPLICATION_JSON;
                filename = "audit-logs-" + Instant.now().toString() + ".json";
            }
            default -> throw new BizException(ErrorCode.VALIDATION_ERROR,
                    "invalid format: " + format + " (expected csv or json)");
        }
        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .header("X-Stream-Fetch-Size", "200")
                .body(body);
    }
}
