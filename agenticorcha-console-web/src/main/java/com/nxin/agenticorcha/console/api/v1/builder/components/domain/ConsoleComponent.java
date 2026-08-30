package com.nxin.agenticorcha.console.api.v1.builder.components.domain;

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
 * Phase 4 JPA entity for the {@code console_components} table.
 *
 * <p>Stores builder-component definitions (prompt templates, node configs,
 * reusable workflow fragments). Tags are persisted as a JSON-serialized
 * string (TEXT) — the Phase 4 wire contract does not yet require querying
 * inside the array, so JSONB↔String is deferred.
 */
@Entity
@Table(name = "console_components")
@Getter
@Setter
public class ConsoleComponent {

    @Id
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, length = 64)
    private String tenantId;

    @Column(name = "name", nullable = false, length = 128)
    private String name;

    @Column(name = "type", nullable = false, length = 32)
    private String type;

    @Column(name = "category", length = 64)
    private String category;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /** JSON-serialized array of strings, e.g. {@code ["foo","bar"]}. */
    @Column(name = "tags", columnDefinition = "TEXT")
    private String tags;

    @Column(name = "published", nullable = false)
    private boolean published;

    @Column(name = "author", length = 64)
    private String author;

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