# Carbon Re-estimation on Product Edit Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Recalculate a product's carbon savings in the background when its title, category, description, or condition changes during an edit.

**Architecture:** Keep the existing post-commit Gemini executor and API response shape. Editing a carbon-relevant field sets the saved item to `waiting` with `carbonSaved = 0`, then schedules an estimate from the saved input snapshot. Repository updates must match that snapshot so an older result cannot overwrite a newer edit.

**Tech Stack:** Java 17+, Spring Boot, Spring Data JPA, PostgreSQL/Flyway, Maven Wrapper, JUnit 5, MockMvc, embedded PostgreSQL test fixture.

**Spec:** `docs/superpowers/specs/2026-12-09-carbon-reestimate-on-edit-design.md`

## Global Constraints

- Preserve existing product API paths and JSON fields.
- Keep Gemini calls asynchronous and schedule them only after the product transaction commits.
- Re-estimate only when title, category, description, or condition changes.
- Do not add a database migration or new endpoint.
- Do not stage, commit, merge, or push changes.

## Review Focus

- A relevant field changes: assert response is `waiting`/`0`, then latest estimate is stored.
- Only unrelated fields change: assert Gemini is not called and existing estimate remains.
- Gemini fails after an edit: assert product edit succeeds and estimate status becomes `failed`.
- A previous estimate is delayed while a newer edit completes: assert the old response cannot overwrite the newer result.
- A relevant field is submitted unchanged: assert no redundant Gemini call.

---

### Task 1: Re-estimate safely after relevant product edits

**Files:**
- Modify: `backend/src/main/java/edu/ncu/systemdesign/product/ProductService.java`
- Modify: `backend/src/main/java/edu/ncu/systemdesign/product/Item.java`
- Modify: `backend/src/main/java/edu/ncu/systemdesign/product/ItemRepository.java`
- Modify: `backend/src/main/java/edu/ncu/systemdesign/carbon/CarbonEstimationService.java`
- Test: `backend/src/test/java/edu/ncu/systemdesign/CarbonProductIntegrationTest.java`
- Plan/spec only: this file and `docs/superpowers/specs/2026-12-09-carbon-reestimate-on-edit-design.md`

**Interfaces:**
- `ProductService.update(...)` detects changes to title, category, description, and condition; after saving, it calls `CarbonEstimationService.triggerEstimation(saved)` only for those changes.
- `CarbonEstimationService` estimates from title, category, description, and condition, and applies success/failure only while the persisted estimation inputs still match its snapshot.
- `ItemRepository` updates carbon value/status by item ID plus the four captured estimation inputs.

- [x] **Step 1: Add failing integration coverage** for relevant-field edits, unchanged/unrelated edits, edit-time Gemini failure, and a delayed old result arriving after a newer edit.
- [x] **Step 2: Run the focused integration test** and confirm the new assertions fail because edits currently do not start estimation (or stale results are accepted).
- [x] **Step 3: Add the item transition** that clears `carbonSaved` and sets estimation status to `waiting`.
- [x] **Step 4: Update the product edit flow** to compare persisted and final values for the four estimation inputs, save first, and schedule only when at least one differs.
- [x] **Step 5: Include condition in the Gemini input** and pass the captured title/category/description/condition into repository success and failure updates; constrain updates to matching current inputs.
- [x] **Step 6: Run focused and full backend tests.**

Run: `./mvnw -Dtest=CarbonProductIntegrationTest test` from `backend/`
Expected: focused integration test passes.

Run: `./mvnw test` from `backend/`
Expected: full Maven test suite passes.
