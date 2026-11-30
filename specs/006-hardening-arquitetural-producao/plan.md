# Implementation Plan: Hardening Arquitetural, Confiabilidade e Prontidão para Produção

**Branch**: `006-hardening-arquitetural-producao` | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/006-hardening-arquitetural-producao/spec.md`

## Summary

Endereçar integralmente todos os pontos críticos (P0, P1 e P2) levantados na revisão de Engenharia de Software Sênior sobre o `fabrica-backend`: extração do módulo técnico puro `fabrica-platform-common` (unificando `PageResponse {data, meta}`, `ProblemDetailFactory`, `SensitiveDataMaskingConverter`, `AuthenticatedActor` e `JwtTokenValidator`), handler global `500` RFC 7807, migrações **Flyway** (`V1__init.sql`) com índice único parcial em PostgreSQL, eliminação de paginação em memória e queries `N+1`, **Transactional Outbox** + `DefaultErrorHandler`/`DeadLetterPublishingRecoverer` (`.DLT`) + proteção contra eventos CQRS fora de ordem, **ShedLock** JDBC nos jobs agendados, **CORS** configurável, **RBAC** nos endpoints operacionais globais, perfis `application-prod.yml` *fail-fast* (TTL 15 min), **Dockerfiles** multi-stage non-root e pipeline **GitHub Actions CI**.

## Technical Context

**Language/Version**: Java 21 (LTS), Maven 3.9+ multi-módulo, Spring Boot `3.2.0`

**New Dependencies**: `org.flywaydb:flyway-core` (gerenciado pelo Spring Boot 3.2.0), `net.javacrumbs.shedlock:shedlock-spring:5.10.2`, `net.javacrumbs.shedlock:shedlock-provider-jdbc-template:5.10.2`

**New Technical Module**: `fabrica-platform-common` (JAR técnico puro, zero entidades/DTOs de domínio)

**Testing**: JUnit 5, `@SpringBootTest`, `MockMvc`, `@EmbeddedKafka` (incluindo teste de `.DLT`, Outbox e ordem CQRS), testes unitários de `fabrica-platform-common` e validação estrutural de Flyway/`application-prod.yml`/`Dockerfile`/CI

**Constraints**: Preservar 100% de compatibilidade dos 41 testes existentes (ajustando apenas `IntegracaoControllerTest` para o novo contrato unificado `{data, meta}` conforme `FR-001` e `integration-openapi.yaml`), manter isolamento Database-per-Service e manter observabilidade da Spec `005` intacta.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constitution (`v1.0.0`) | Avaliação Pré-Research | Avaliação Pós-Design (Phase 1) | Evidência / Mecanismo |
|---|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | PASS | `spec.md`, `checklists/requirements.md`, `research.md`, `data-model.md`, `contracts/hardening-contracts.yaml`, `quickstart.md` e `plan.md` produzidos antes do código. |
| **II. Bounded Context & Database-per-Service** | PASS | PASS | `fabrica-platform-common` contém **apenas** primitivas técnicas (zero entidades, repositórios ou DTOs de domínio); cada serviço mantém seu banco e seu próprio `V1__init.sql`. |
| **III. Contratos Explícitos & RFC 7807** | PASS | PASS | Unifica `PageResponse` (`{data, meta}`) inclusive no `integration-openapi.yaml` e fecha `HTTP 500` em `application/problem+json` nos 4 serviços. |
| **IV. Test-First (TDD)** | PASS | PASS | Novos testes TDD cobrindo `{data, meta}` no `integration-service`, `500` RFC 7807, RBAC `403`, CORS preflight, Outbox, `.DLT`, ordem CQRS, batch loading sem `N+1` e validação de Flyway/`prod`/`Dockerfile`/CI. |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | PASS | `application-prod.yml` sem segredos default, access token 15 min em prod, RBAC `ADMINISTRADOR` em endpoints globais, CORS explícito, imagens Docker non-root. |
| **VI. Resiliência & ACL Externa** | PASS | PASS | Transactional Outbox + relay com ShedLock + `DefaultErrorHandler` com backoff e `.DLT` + callback de erro de publicação Kafka com métrica. |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | PASS | `ADR-006` + atualização de `01-diario-de-bordo-sdd.md` e `04-metricas-consumo-e-qualidade.md` em `tcc1/Documentos auxiliares/`. |

**Resultado do Gate:** **APROVADO** — 7/7 princípios da Constitution (`v1.0.0`) validados integralmente.

## Project Structure

```text
fabrica-backend/
├── pom.xml                                                 # Adicionar <module>fabrica-platform-common</module> + versão ShedLock
├── .github/workflows/ci.yml                                # Pipeline CI: mvn test -B + docker compose config -q
├── fabrica-platform-common/                                # Novo módulo técnico puro (zero domínio)
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/fabrica/platform/
│       │   ├── dto/PageResponse.java                       # Envelope único {data, meta}
│       │   ├── exception/ProblemDetailFactory.java         # Fábrica RFC 7807 compartilhada
│       │   ├── observability/SensitiveDataMaskingConverter.java
│       │   └── security/
│       │       ├── AuthenticatedActor.java                 # Ator stateless para equipment/scheduling/integration
│       │       └── JwtTokenValidator.java
│       └── test/java/com/fabrica/platform/PlatformCommonTest.java
├── iam-service/
│   ├── Dockerfile                                          # Multi-stage JRE 21 slim non-root
│   └── src/main/resources/
│       ├── application-prod.yml                            # Fail-fast sem defaults, ddl-auto=validate, JWT 15m
│       └── db/migration/V1__init.sql                       # Schema iam_db
├── equipment-service/
│   ├── Dockerfile
│   └── src/main/resources/
│       ├── application-prod.yml
│       └── db/migration/V1__init.sql                       # Schema equipment_db
├── scheduling-service/
│   ├── Dockerfile
│   └── src/main/
│       ├── java/com/fabrica/scheduling/
│       │   ├── config/ShedLockConfig.java                  # ShedLock JDBC
│       │   ├── domain/OutboxEvent.java & OutboxStatus.java
│       │   ├── repository/OutboxEventRepository.java
│       │   └── messaging/OutboxRelayService.java           # @Scheduled + @SchedulerLock
│       └── resources/
│           ├── application-prod.yml
│           └── db/migration/V1__init.sql                   # Schema scheduling_db + outbox_events + shedlock + índice único parcial
└── integration-service/
    ├── Dockerfile
    └── src/main/
        ├── java/com/fabrica/integration/
        │   ├── config/ShedLockConfig.java
        │   ├── domain/OutboxEvent.java & OutboxStatus.java
        │   ├── repository/OutboxEventRepository.java
        │   └── messaging/OutboxRelayService.java
        └── resources/
            ├── application-prod.yml
            └── db/migration/V1__init.sql                   # Schema integration_db + outbox_events + shedlock
```

## Complexity Tracking

Nenhuma violação da Constitution — o módulo `fabrica-platform-common` é estritamente técnico (sem modelos de domínio), mantendo total autonomia de Bounded Contexts.
