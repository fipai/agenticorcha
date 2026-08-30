package com.nxin.agenticorcha.console.api.v1.builder.workflows.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * Phase 4 JPA entity for the {@code console_workflows} table.
 *
 * <p>Stores workflow definitions: nodes + edges + entryNodeId + published.
 * {@code nodes} and {@code edges} are persisted as JSON-serialized strings
 * (TEXT) so the Phase 4 wire contract can round-trip without JSONB binding.
 */
@Entity
@Table(name = "console_workflows")
@Getter
@Setter
public class ConsoleWorkflow {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "name", nullable = false, length = 128)
    private String name;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /** JSON-serialized array of {@link com.nxin.agenticorcha.console.api.v1.builder.workflows.dto.NodeDto}. */
    @Column(name = "nodes", nullable = false, columnDefinition = "TEXT")
    private String nodes;

    /** JSON-serialized array of {@link com.nxin.agenticorcha.console.api.v1.builder.workflows.dto.EdgeDto}. */
    @Column(name = "edges", nullable = false, columnDefinition = "TEXT")
    private String edges;

    @Column(name = "entry_node_id", length = 64)
    private String entryNodeId;

    @Column(name = "published", nullable = false)
    private boolean published;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}