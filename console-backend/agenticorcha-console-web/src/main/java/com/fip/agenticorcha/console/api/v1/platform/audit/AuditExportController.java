package com.fip.agenticorcha.console.api.v1.platform.audit;

import com.fip.agenticorcha.console.api.v1.platform.audit.service.AuditExportService;
import com.fip.agenticorcha.console.common.error.BizException;
import com.fip.agenticorcha.console.common.error.ErrorCode;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.Instant;

/**
 * Phase 6 platform-export surface. Streams audit log exports in CSV or
 * JSON.
 *
 * <p>The body is written synchronously to {@link HttpServletResponse}
 * rather than returned as a {@code StreamingResponseBody}: the latter
 * triggers an ASYNC dispatch, and Spring Security re-authorizes that
 * dispatch with an empty SecurityContext, so {@code @PreAuthorize}
 * denies and Tomcat logs an {@code AuthorizationDeniedException} stack
 * per export call even though the file itself downloads fine. Row-level
 * streaming (JDBC {@code setFetchSize(200)}) is unchanged, so memory
 * stays bounded regardless of row count.
 */
@RestController
@RequestMapping("/api/v1/audit/export")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('admin','owner')")
public class AuditExportController {

    private final AuditExportService auditExportService;

    @GetMapping
    public void export(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(value = "format", required = false, defaultValue = "csv") String format,
            HttpServletResponse response) throws IOException {
        String normalized = format == null ? "csv" : format.trim().toLowerCase();
        MediaType contentType;
        String filename;
        switch (normalized) {
            case "csv" -> {
                contentType = MediaType.parseMediaType("text/csv; charset=utf-8");
                filename = "audit-logs-" + Instant.now() + ".csv";
            }
            case "json" -> {
                contentType = MediaType.APPLICATION_JSON;
                filename = "audit-logs-" + Instant.now() + ".json";
            }
            default -> throw new BizException(ErrorCode.VALIDATION_ERROR,
                    "invalid format: " + format + " (expected csv or json)");
        }
        response.setContentType(contentType.toString());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + filename + "\"");
        response.setHeader("X-Stream-Fetch-Size", "200");
        if (contentType == MediaType.APPLICATION_JSON) {
            auditExportService.writeJson(response.getOutputStream(), principal);
        } else {
            auditExportService.writeCsv(response.getOutputStream(), principal);
        }
    }
}
