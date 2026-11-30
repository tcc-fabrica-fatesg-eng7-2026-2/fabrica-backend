# Implementation Plan: Camada Anticorrupção de Integração com a Empresa Terceirizada e Coleta Automática de Certificados

**Branch**: `004-integracao-terceirizada` | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/004-integracao-terceirizada/spec.md`

## Summary

Criar o quarto e último microserviço do monorepo — `integration-service` (porta `8084`, banco isolado `integration_db`) — atuando como **Camada Anticorrupção (ACL)** entre o ecossistema interno (Apache Kafka) e o sistema da empresa terceirizada (`system-api-mock` / Metrika): consumo idempotente de `BookExternalCalibrationCommand`, autenticação/reautenticação JWT transparente no Metrika via `RestClient`, resolução ou cadastro automático de equipamento pela TAG, abertura idempotente de calibração (`Idempotency-Key`), retries em falhas transitórias + DLQ (`integration.calibration.dlq`) + `BookingSucceeded`/`BookingFailed`, rotina de polling em segundo plano (`@Scheduled` + `POST /api/v1/integracoes/sincronizar`) coletando certificados finalizados (`CertificateCollected`), consumo idempotente de `CalibrationConcluded` para auditoria ERP e APIs REST de observabilidade com JWT stateless + multi-filial + RFC 7807.

## Technical Context

**Language/Version**: Java 21 (LTS) com Apache Maven 3.9+ (módulo `integration-service` adicionado ao POM pai `com.fabrica:fabrica-backend:0.1.0-SNAPSHOT`)

**Primary Dependencies**: Spring Boot `3.2.0` (`spring-boot-starter-web` com `RestClient`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`), `spring-kafka`, `jjwt` (`0.11.5`), `postgresql` (runtime), `h2` (test)

**Storage**: PostgreSQL 16 (`integration_db` via Docker Compose em dev); H2 em memória (`MODE=PostgreSQL`) nos testes automatizados

**Testing**: JUnit 5, `@SpringBootTest`, `MockMvc`, `spring-kafka-test` (`@EmbeddedKafka`) e servidor HTTP embarcado (`com.sun.net.httpserver.HttpServer` nativo do JDK 21) simulando fielmente o Metrika

**Target Platform**: Linux server / Docker Compose local (porta `8084` integrando com Metrika em `http://localhost:8000/api/v1`)

**Project Type**: Microserviço gateway ACL (consumidor/produtor Kafka + cliente REST + scheduler de polling + API de observabilidade) dentro do monorepo `fabrica-backend`

**Performance Goals**: Health check < 1s (SC-005); abertura/consulta no Metrika com timeout configurável e isolamento de falhas por item durante o lote de polling

**Constraints**: Isolamento Database-per-Service (`integration_db`); nenhuma credencial ou token externo persistido ou gravado em `logs_integracao`; reautenticação automática `401`; retries controlados em `5xx`/timeout; DLQ em falha definitiva; segurança JWT stateless + multi-filial + RFC 7807

**Scale/Scope**: Orquestração de dezenas a centenas de calibrações simultâneas em aberto contra o sistema terceirizado

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constitution (`v1.0.0`) | Avaliação Pré-Research | Avaliação Pós-Design (Phase 1) | Evidência / Mecanismo |
|---|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | PASS | `spec.md` validado (16/16); `research.md`, `data-model.md`, `contracts/` e `quickstart.md` produzidos antes de qualquer código. |
| **II. Bounded Context & Database-per-Service** | PASS | PASS | Banco isolado `integration_db`; comunicação com `scheduling-service` exclusivamente via Kafka. |
| **III. Contratos Explícitos & RFC 7807** | PASS | PASS | OpenAPI 3.1 (`contracts/integration-openapi.yaml`), JSON Schema (`contracts/integration-events.json`), erros RFC 7807 via `ProblemDetail`. |
| **IV. Test-First (TDD)** | PASS | PASS | Testes de cliente HTTP real (reauth 401, retry 503), polling com isolamento de falhas, API de observabilidade e `@EmbeddedKafka` planejados em RED → GREEN. |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | PASS | JWT stateless + isolamento por `filialId` (`-1` admin global); sanitização de logs sem vazamento de tokens/senhas externas. |
| **VI. Resiliência & ACL Externa** | PASS | PASS | Toda comunicação Metrika isolada em `MetrikaApiClient` com cache de token + reauth `401`, `Idempotency-Key`, retries configuráveis, `LogIntegracao`, DLQ (`integration.calibration.dlq`) e polling em segundo plano. |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | PASS | Diário de bordo e métricas atualizados em `tcc1/Documentos auxiliares/`. |

**Resultado do Gate:** **APROVADO** — todos os 7 princípios da Constitution (`I` a `VII`) validados integralmente!

## Project Structure

### Documentation (this feature)

```text
specs/004-integracao-terceirizada/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── checklists/
│   └── requirements.md
├── contracts/
│   ├── integration-openapi.yaml
│   └── integration-events.json
└── tasks.md                            # A ser gerado por /speckit-tasks
```

### Source Code (repository root)

```text
fabrica-backend/
├── pom.xml                             # Adicionar <module>integration-service</module>
└── integration-service/
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/fabrica/integration/
        │   │   ├── IntegrationApplication.java
        │   │   ├── client/
        │   │   │   ├── MetrikaApiClient.java
        │   │   │   ├── MetrikaCalibrationStatus.java
        │   │   │   └── MetrikaClientException.java
        │   │   ├── config/
        │   │   │   ├── KafkaConfig.java
        │   │   │   └── MetrikaProperties.java
        │   │   ├── controller/
        │   │   │   ├── HealthController.java
        │   │   │   └── IntegracaoController.java
        │   │   ├── domain/
        │   │   │   ├── EventoProcessado.java
        │   │   │   ├── IntegracaoCalibracao.java
        │   │   │   ├── LogIntegracao.java
        │   │   │   ├── MapeamentoEquipamentoExterno.java
        │   │   │   ├── StatusIntegracao.java
        │   │   │   └── TipoOperacaoIntegracao.java
        │   │   ├── dto/
        │   │   │   ├── HealthResponse.java
        │   │   │   ├── IntegracaoCalibracaoResponse.java
        │   │   │   ├── LogIntegracaoResponse.java
        │   │   │   ├── PageResponse.java
        │   │   │   └── SincronizacaoResumoResponse.java
        │   │   ├── exception/
        │   │   │   ├── AccessScopeDeniedException.java
        │   │   │   └── GlobalExceptionHandler.java
        │   │   ├── messaging/
        │   │   │   ├── IntegrationEnvelope.java
        │   │   │   ├── IntegrationMessage.java
        │   │   │   ├── IntegrationPublisher.java
        │   │   │   ├── IntegrationTopic.java
        │   │   │   └── SchedulingCommandsConsumer.java
        │   │   ├── repository/
        │   │   │   ├── EventoProcessadoRepository.java
        │   │   │   ├── IntegracaoCalibracaoRepository.java
        │   │   │   ├── LogIntegracaoRepository.java
        │   │   │   └── MapeamentoEquipamentoExternoRepository.java
        │   │   ├── security/
        │   │   │   ├── AuthenticatedActor.java
        │   │   │   ├── JwtAuthenticationFilter.java
        │   │   │   ├── JwtTokenValidator.java
        │   │   │   └── SecurityConfig.java
        │   │   └── service/
        │   │       ├── CalibrationBookingService.java
        │   │       ├── CertificatePollingService.java
        │   │       ├── ErpAuditService.java
        │   │       └── IntegracaoQueryService.java
        │   └── resources/
        │       └── application.yml
        └── test/
            ├── java/com/fabrica/integration/
            │   ├── client/
            │   │   └── MetrikaApiClientTest.java
            │   ├── controller/
            │   │   ├── HealthControllerTest.java
            │   │   └── IntegracaoControllerTest.java
            │   ├── messaging/
            │   │   └── IntegrationSagaEndToEndTest.java
            │   └── support/
            │       ├── FakeMetrikaServer.java
            │       └── TestJwtFactory.java
            └── resources/
                └── application.yml
```

**Structure Decision**: Quarto submódulo Maven `integration-service` completando a arquitetura de 4 microserviços da Constitution (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`), com `MetrikaApiClient` encapsulando 100% da comunicação HTTP externa e testado sobre um `FakeMetrikaServer` HTTP real embarcado.

## Complexity Tracking

Nenhuma violação da Constitution — seção não aplicável.
