package com.nxin.agenticorcha.console.api.v1.runtime.versions.repo;

import com.nxin.agenticorcha.console.api.v1.runtime.versions.domain.RuntimeVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Phase 6 repository for {@link RuntimeVersion}.
 *
 * <p>Runtime versions are global (no tenant scope) — operator-managed.
 */
public interface RuntimeVersionRepository extends JpaRepository<RuntimeVersion, UUID> {

    List<RuntimeVersion> findAllByOrderByReleasedAtDesc();

    List<RuntimeVersion> findByAgentIdOrderByReleasedAtDesc(String agentId);

    Optional<RuntimeVersion> findById(UUID id);

    long countByActive(boolean active);
}
