# TaskRun Submit Decision Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:executing-plans to implement this plan with review checkpoints.

**Goal:** Add an explicit AgenticOrcha adapter from a completed TaskRun to a pending DecisionOps Decision.

**Architecture:** A thin TaskController command loads the tenant-isolated TaskRun detail, builds options from BusinessDeliverables, and calls DecisionOps with the current JWT. No automatic completion hook is added.

**Tech Stack:** Spring Boot, RestTemplate, Resilience4j, JUnit/WireMock.

---

## Tasks

- Add DTO for the submit command and result.
- Add DecisionOps RestTemplate/client with UUID tenant validation and bearer forwarding.
- Add TaskService command method and controller endpoint.
- Add focused adapter tests for UUID tenant, empty deliverables, headers, and downstream errors.
- Run module tests and `git diff --check`, preserving existing dirty Task Center work.
