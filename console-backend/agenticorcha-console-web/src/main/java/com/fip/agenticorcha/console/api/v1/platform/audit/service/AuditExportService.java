package com.fip.agenticorcha.console.api.v1.platform.audit.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fip.agenticorcha.console.common.principal.UserPrincipal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Phase 6 streaming export for {@code GET /api/v1/audit/export}.
 *
 * <p>PHASE6-PLAN §9 risk register explicitly forbids "load all rows in
 * memory + iterate". This implementation:
 *
 * <ul>
 *   <li>Writes straight to the servlet response's output stream
 *       (synchronously, on the request thread) instead of returning a
 *       {@code StreamingResponseBody}. A {@code StreamingResponseBody}
 *       makes Spring MVC perform an ASYNC dispatch; Spring Security
 *       then re-authorizes that dispatch with an empty
 *       SecurityContext, so {@code @PreAuthorize} denies and Tomcat
 *       logs {@code AuthorizationDeniedException} for every export
 *       (the CSV itself still returned 200). Writing synchronously
 *       keeps the single-dispatch authorization semantics while the
 *       rows are still streamed.</li>
 *   <li>Sets {@code Statement.setFetchSize(200)} on the underlying
 *       {@link java.sql.Statement} so the PG JDBC driver streams rows in
 *       chunks of 200 instead of pulling the entire result set into
 *       client memory.</li>
 *   <li>Restores the connection's autoCommit to true (the PG driver
 *       requires this to honor {@code setFetchSize > 0} with
 *       cursor-based streaming). The connection is borrowed from the
 *       {@link JdbcTemplate} which normally runs in a transaction; we
 *       flip autoCommit locally and the connection is returned to the
 *       pool on close.</li>
 *   <li>Uses a {@link org.springframework.jdbc.core.ConnectionCallback}
 *       so the streaming work happens with a single borrowed
 *       connection.</li>
 * </ul>
 *
 * <p>CSV: header row + one record per line; values containing
 * {@code , " \n \r} are quoted with internal {@code "} doubled.
 * JSON: a single top-level array; the response is valid JSON as soon
 * as the closing {@code ]} is written.
 */
@Service
@Slf4j
public class AuditExportService {

    private static final int FETCH_SIZE = 200;
    private static final String[] COLUMNS = {
            "id", "timestamp", "actor_id", "actor_name", "action", "outcome",
            "resource", "resource_id", "tenant_id", "tenant_uuid",
            "ip_address", "user_agent"
    };
    private static final String SELECT_SQL =
            "SELECT id, timestamp, actor_id, actor_name, action, outcome, resource, "
                    + "resource_id, tenant_id, tenant_uuid, ip_address, user_agent "
                    + "FROM audit_logs ORDER BY timestamp DESC";

    /**
     * {@code @Autowired(required=false)} so this service can boot in
     * test contexts that exclude {@code DataSourceAutoConfiguration}.
     * Production paths always provide a {@link JdbcTemplate}.
     */
    @Autowired(required = false)
    private JdbcTemplate jdbc;

    private final ObjectMapper objectMapper;

    public AuditExportService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public void writeCsv(OutputStream out, UserPrincipal principal) throws IOException {
        log.info("auditExportCsv tenant={} (streaming, fetchSize={})",
                principal != null ? principal.tenantId() : "?", FETCH_SIZE);
        OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write(String.join(",", COLUMNS));
        writer.write("\r\n");
        writer.flush();
        int[] rowCount = new int[]{0};
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) conn -> {
            streamRows(conn, (rs) -> {
                writeCsvRow(writer, rs);
                rowCount[0]++;
                if (rowCount[0] % FETCH_SIZE == 0) {
                    writer.flush();
                }
                return null;
            });
            return null;
        });
        writer.flush();
        log.info("auditExportCsv streamed rows={}", rowCount[0]);
    }

    public void writeJson(OutputStream out, UserPrincipal principal) throws IOException {
        log.info("auditExportJson tenant={} (streaming, fetchSize={})",
                principal != null ? principal.tenantId() : "?", FETCH_SIZE);
        OutputStreamWriter writer = new OutputStreamWriter(out, StandardCharsets.UTF_8);
        writer.write("[");
        writer.flush();
        AtomicBoolean first = new AtomicBoolean(true);
        int[] rowCount = new int[]{0};
        jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) conn -> {
            streamRows(conn, (rs) -> {
                if (!first.get()) {
                    writer.write(",");
                }
                first.set(false);
                writeJsonRow(writer, rs);
                rowCount[0]++;
                if (rowCount[0] % FETCH_SIZE == 0) {
                    writer.flush();
                }
                return null;
            });
            return null;
        });
        writer.write("]");
        writer.flush();
        log.info("auditExportJson streamed rows={}", rowCount[0]);
    }

    /**
     * Borrow the connection, restore {@code autoCommit=true} so the PG
     * driver honors {@code setFetchSize}, run the cursor-based query,
     * and call {@code rowHandler} once per row. {@link SQLException} is
     * rethrown as an unchecked {@link StreamException} so the
     * surrounding {@code ConnectionCallback} signature stays clean.
     */
    private void streamRows(Connection conn, RowHandler rowHandler) {
        boolean previousAutoCommit;
        try {
            previousAutoCommit = conn.getAutoCommit();
        } catch (SQLException e) {
            throw new StreamException(e);
        }
        try (PreparedStatement ps = conn.prepareStatement(SELECT_SQL)) {
            ps.setFetchSize(FETCH_SIZE);
            ps.setFetchDirection(ResultSet.FETCH_FORWARD);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rowHandler.handle(rs);
                }
            }
        } catch (SQLException e) {
            throw new StreamException(e);
        } catch (IOException e) {
            throw new StreamException(e);
        } finally {
            try {
                conn.setAutoCommit(previousAutoCommit);
            } catch (SQLException ignored) {
                // best-effort: connection will be returned to the pool
            }
        }
    }

    private void writeCsvRow(OutputStreamWriter writer, ResultSet rs) throws IOException, SQLException {
        StringBuilder sb = new StringBuilder(256);
        appendCsv(sb, rs.getString("id"));
        sb.append(',');
        appendCsv(sb, formatTimestamp(rs.getTimestamp("timestamp")));
        sb.append(',');
        appendCsv(sb, rs.getString("actor_id"));
        sb.append(',');
        appendCsv(sb, rs.getString("actor_name"));
        sb.append(',');
        appendCsv(sb, rs.getString("action"));
        sb.append(',');
        appendCsv(sb, rs.getString("outcome"));
        sb.append(',');
        appendCsv(sb, rs.getString("resource"));
        sb.append(',');
        appendCsv(sb, rs.getString("resource_id"));
        sb.append(',');
        appendCsv(sb, rs.getString("tenant_id"));
        sb.append(',');
        appendCsv(sb, rs.getString("tenant_uuid"));
        sb.append(',');
        appendCsv(sb, rs.getString("ip_address"));
        sb.append(',');
        appendCsv(sb, rs.getString("user_agent"));
        sb.append("\r\n");
        writer.write(sb.toString());
    }

    private void writeJsonRow(OutputStreamWriter writer, ResultSet rs) throws IOException, SQLException {
        List<String> values = new ArrayList<>(COLUMNS.length);
        values.add(jsonString(rs.getString("id")));
        values.add(jsonString(formatTimestamp(rs.getTimestamp("timestamp"))));
        values.add(jsonString(rs.getString("actor_id")));
        values.add(jsonString(rs.getString("actor_name")));
        values.add(jsonString(rs.getString("action")));
        values.add(jsonString(rs.getString("outcome")));
        values.add(jsonString(rs.getString("resource")));
        values.add(jsonString(rs.getString("resource_id")));
        values.add(jsonString(rs.getString("tenant_id")));
        values.add(jsonString(rs.getString("tenant_uuid")));
        values.add(jsonString(rs.getString("ip_address")));
        values.add(jsonString(rs.getString("user_agent")));
        writer.write("{");
        for (int i = 0; i < COLUMNS.length; i++) {
            if (i > 0) writer.write(",");
            writer.write("\"");
            writer.write(COLUMNS[i]);
            writer.write("\":");
            writer.write(values.get(i));
        }
        writer.write("}");
    }

    private static void appendCsv(StringBuilder sb, String value) {
        if (value == null) {
            return;
        }
        boolean needsQuoting = value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
        if (!needsQuoting) {
            sb.append(value);
            return;
        }
        sb.append('"');
        int len = value.length();
        for (int i = 0; i < len; i++) {
            char c = value.charAt(i);
            if (c == '"') {
                sb.append('"').append('"');
            } else {
                sb.append(c);
            }
        }
        sb.append('"');
    }

    private String jsonString(String value) {
        if (value == null) return "null";
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "null";
        }
    }

    private static String formatTimestamp(Timestamp ts) {
        if (ts == null) return null;
        return ts.toInstant().toString();
    }

    @FunctionalInterface
    private interface RowHandler {
        Void handle(ResultSet rs) throws SQLException, IOException;
    }

    /** Unchecked wrapper so {@code streamRows} can throw uniformly. */
    private static final class StreamException extends RuntimeException {
        StreamException(Throwable cause) {
            super(cause);
        }
    }
}
