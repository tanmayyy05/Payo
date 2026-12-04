# Payo — Version & Compatibility Matrix

Checked against official documentation and the local Windows 11 development machine on `2026-12-04`.

## Local Machine Runtime Versions
- **Java**: `25.0.2` LTS (`C:\java\jdk-25.0.2`)
- **Apache Maven**: `3.9.16`
- **Node.js / npm**: `v26.5.0` / `12.0.1`
- **Python**: `3.14.6`
- **Docker**: `29.7.2`
- **Git**: `2.55.0.windows.1`

## Explicit Compatibility Resolutions

### 1. Spring Boot `4.1.1` & JUnit Version Resolution
- **Checklist Conflict**: `Documentations/Project_mvp_Roadmap.pdf` listed `Spring Boot 4.1.1` together with `JUnit 5`.
- **Investigation & Build Result**: Spring Boot `4.0` and `4.1` (built on Spring Framework `7.0.9`) transitioned `spring-boot-dependencies` test management (`org.junit:junit-bom`) from JUnit 5 to **JUnit 6** (`org.junit.jupiter:junit-jupiter:6.0.3` resolved by Maven). Spring Boot `4.1.1` also uses Spring Security `7.1.1`, Mockito `5.23.0`, Jackson 3 (`tools.jackson`), and replaces legacy `@MockBean` with `@MockitoBean`.
- **Chosen Resolution**: Pin **`spring-boot-starter-parent` `4.1.1`** and use the **BOM-managed JUnit `6.0.3`** supplied by `spring-boot-starter-test` without manually importing a conflicting JUnit 5 BOM, and use `spring-security-oauth2-jose` (`nimbus-jose-jwt`) to avoid Jackson 2/3 clashes in JWT signing.

### 2. Springdoc OpenAPI
- **Chosen Resolution**: Use **`springdoc-openapi-starter-webmvc-ui` `3.1.1`** (the `3.x` major line required for Spring Boot 4 / Spring Framework 7; `2.x` targets Spring Boot 3).

### 3. Flyway & PostgreSQL `18`
- **Chosen Resolution**: Target **`postgres:18-alpine`** in Docker Compose with `spring-boot-starter-flyway` / `flyway-database-postgresql` and `org.postgresql:postgresql` managed by Boot `4.1.1` (overriding `flyway.version` only if Flyway's PostgreSQL 18 metadata check warns).

### 4. Web (`kiosk-web`) vs. Mobile (`customer-mobile`) React Pairing
- `kiosk-web` uses **React `19.3.x` + TypeScript `5.x` + Vite `8.x` + React Router `7.x`**.
- `customer-mobile` (Phase 2, **React Native `0.87.x`**) will keep its template-matched internal React version and Metro bundler rather than forcing React `19.3.x`.

### 5. Python `3.14.6` & Computer Vision (Phase 3)
- `opencv-python-headless` provides Python `3.14` wheels starting at `4.13.0.92+`.
- Face embedding & liveness models remain **unselected** until Phase 3 evaluates licensing, accuracy, bias, liveness, latency, and Python `3.14` wheel compatibility (or isolates `face-service` in a Python `3.13` venv/container).
