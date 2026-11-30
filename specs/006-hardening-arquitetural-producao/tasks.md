# Tasks: Hardening Arquitetural, Confiabilidade e Prontidão para Produção

**Input**: Design documents from `/specs/006-hardening-arquitetural-producao/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/hardening-contracts.yaml`, `quickstart.md`

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated tests written and verified failing before implementation.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`, `[US2]`, `[US3]`, `[US4]`, `[US5]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup & Módulo Técnico Comum (`fabrica-platform-common` — US5 Foundation)

**Purpose**: Registrar `fabrica-platform-common` no POM pai, adicionar gestão de versões `flyway-core` e `shedlock` (`5.10.2`), e disponibilizar primitivas técnicas sem domínio (`PageResponse`, `ProblemDetailFactory`, `SensitiveDataMaskingConverter`, `AuthenticatedActor`, `JwtTokenValidator`).

- [ ] T001 Adicionar `<module>fabrica-platform-common</module>` e propriedade `<shedlock.version>5.10.2</shedlock.version>` no POM agregador raiz em `pom.xml`, e criar `fabrica-platform-common/pom.xml`
- [ ] T002 [P] [US5] Escrever `PlatformCommonTest` testando `PageResponse<T>` (`{data, meta}`), `ProblemDetailFactory`, `SensitiveDataMaskingConverter` e `JwtTokenValidator`/`AuthenticatedActor` em `fabrica-platform-common/src/test/java/com/fabrica/platform/PlatformCommonTest.java`
- [ ] T003 [US5] Implementar `PageResponse<T>`, `ProblemDetailFactory`, `SensitiveDataMaskingConverter`, `AuthenticatedActor` e `JwtTokenValidator` (zero entidades/regras de domínio) em `fabrica-platform-common/src/main/java/com/fabrica/platform/`
- [ ] T004 [P] Adicionar dependência `fabrica-platform-common`, `org.flywaydb:flyway-core` nos 4 microserviços e `shedlock-spring` + `shedlock-provider-jdbc-template` em `scheduling-service/pom.xml` e `integration-service/pom.xml`

---

## Phase 2: User Story 1 - Uniformidade de Contratos REST (`PageResponse` & RFC 7807 `500`) (Priority: P0) 🎯 MVP

**Goal**: Padronizar o envelope de paginação `{data, meta}` nos 4 microserviços (alinhando `integration-service` + `integration-openapi.yaml`) e garantir retorno `HTTP 500` em `application/problem+json` + `log.error` para exceções inesperadas nos 4 `GlobalExceptionHandler`.

**Independent Test**: Executar `HardeningRestContractTest` em `integration-service` e `scheduling-service` verificando `$.data`/`$.meta` e `500` em `application/problem+json` sem stack trace.

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T005 [P] [US1] Atualizar `IntegracaoControllerTest` para exigir envelope unificado `$.data` + `$.meta.{page,size,totalElements,totalPages}` e adicionar `HardeningRestContractTest` validando `HTTP 500` RFC 7807 (`application/problem+json`, `type=https://fabrica.local/problems/internal-error`), RBAC `403` em `/integracoes/sincronizar` e CORS preflight `OPTIONS` em `integration-service/src/test/java/com/fabrica/integration/`

### Implementation for User Story 1

- [ ] T006 [P] [US1] Migrar `PageResponse` (e `SensitiveDataMaskingConverter` nos `logback-spring.xml`) dos 4 serviços para `com.fabrica.platform.dto.PageResponse` (`{data, meta}`), atualizar `specs/004-integracao-terceirizada/contracts/integration-openapi.yaml` e reutilizar `ProblemDetailFactory` em `iam-service`, `equipment-service`, `scheduling-service` e `integration-service`
- [ ] T007 [P] [US1] Adicionar `@ExceptionHandler(Exception.class)` nos 4 `GlobalExceptionHandler` registrando `log.error(...)` sanitizado e retornando `HTTP 500` em `application/problem+json` (`https://fabrica.local/problems/internal-error`) sem vazar stack trace ou segredos em `{iam,equipment,scheduling,integration}-service/src/main/java/com/fabrica/*/exception/GlobalExceptionHandler.java`

---

## Phase 3: User Story 2 - Migrações Flyway (`V1__init.sql`) e Eliminação de Queries `N+1` (Priority: P0) 🎯 MVP

**Goal**: Criar scripts Flyway `V1__init.sql` para os 4 bancos isolados (incluindo `outbox_events`, `shedlock` e índice único parcial `uq_agendamento_aberto_instrumento`), empurrar `situacaoPrazo` + paginação para SQL em `PainelVencimentoService` e resolver associações em lote (`findAllById`/`IN`) em `PainelVencimentoService`, `InstrumentoService`, `AgendamentoService` e `CertificadoService`.

**Independent Test**: Executar testes de paginação SQL para todos os 4 valores de `SituacaoPrazo` (`NO_PRAZO`, `CALIBRAR`, `ATRASADO`, `SEM_CRONOGRAMA`) e validação estrutural dos 4 scripts Flyway `V1__init.sql`.

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T008 [P] [US2] Escrever `HardeningPersistenceAndQueryTest` em `scheduling-service` cobrindo paginação SQL do `PainelVencimentoService` para todos os 4 `SituacaoPrazo` (`NO_PRAZO`, `CALIBRAR`, `ATRASADO`, `SEM_CRONOGRAMA`) + batch loading de terceirizadas e agendamentos abertos, além da presença/integridade dos 4 scripts Flyway `V1__init.sql` (incluindo `uq_agendamento_aberto_instrumento`, `outbox_events` e `shedlock`) em `scheduling-service/src/test/java/com/fabrica/scheduling/hardening/HardeningPersistenceAndQueryTest.java`

### Implementation for User Story 2

- [ ] T009 [P] [US2] Criar scripts Flyway `V1__init.sql` correspondentes ao schema de cada banco isolado (`iam_db`, `equipment_db`, `scheduling_db` com `outbox_events`, `shedlock` e índice único parcial `uq_agendamento_aberto_instrumento`, e `integration_db` com `outbox_events` e `shedlock`) conforme `data-model.md` (`shedlock.name`, `shedlock.lock_until`, `shedlock.locked_at`, `shedlock.locked_by`) em `{iam,equipment,scheduling,integration}-service/src/main/resources/db/migration/V1__init.sql`
- [ ] T010 [US2] Refatorar `PainelVencimentoService.list` e `AgendamentoCalibracaoRepository` (`findInstrumentoIdsWithOpenBooking`) para filtrar `SituacaoPrazo` e paginar via SQL `Specification` + `PageRequest`, carregando nomes de terceirizadas e flags de agendamento aberto em lote em `scheduling-service/src/main/java/com/fabrica/scheduling/service/PainelVencimentoService.java` e `scheduling-service/src/main/java/com/fabrica/scheduling/repository/AgendamentoCalibracaoRepository.java`
- [ ] T011 [P] [US2] Eliminar `N+1` nas listagens paginadas de `InstrumentoService.list` (`equipment-service`), `AgendamentoService.list` e `CertificadoService.list` (`scheduling-service`) resolvendo departamentos/terceirizadas/instrumentos da página em lote via `findAllById`

---

## Phase 4: User Story 3 - Confiabilidade Kafka: Outbox, Callback Verificado, ErrorHandler/DLT e Ordem CQRS (Priority: P0) 🎯 MVP

**Goal**: Garantir atomicidade de publicação via **Transactional Outbox** (`outbox_events` + relay `@Scheduled`) em `scheduling-service` e `integration-service`, callback `.whenComplete` com `log.error` + métrica `fabrica.kafka.publish.errors` nos 4 publishers, `DefaultErrorHandler` + `DeadLetterPublishingRecoverer` (`.DLT`) nos consumidores Kafka e proteção contra eventos CQRS fora de ordem (`updatedAt`) em `SnapshotSyncService`.

**Independent Test**: Executar `KafkaReliabilityAndOrderTest` validando: (1) gravação de `OutboxEvent`, (2) envio de poison pill para `.DLT` via `DefaultErrorHandler` com `@EmbeddedKafka`, e (3) rejeição de evento `InstrumentUpdated` com `updatedAt` mais antigo em `SnapshotSyncService`.

### Tests for User Story 3 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T012 [P] [US3] Escrever `KafkaReliabilityAndOrderTest` em `scheduling-service` testando: (1) gravação transacional de `OutboxEvent` ao disparar `BookExternalCalibrationCommand`, (2) rejeição de evento CQRS `InstrumentUpdated` fora de ordem (`updatedAt` anterior ao snapshot atual), e (3) encaminhamento automático de mensagem corrompida (poison pill) para `equipment.instrument.events.DLT` via `DefaultErrorHandler` com `@EmbeddedKafka` em `scheduling-service/src/test/java/com/fabrica/scheduling/hardening/KafkaReliabilityAndOrderTest.java`

### Implementation for User Story 3

- [ ] T013 [P] [US3] Criar `OutboxStatus`, entidade `OutboxEvent` (`OutboxEvent.id`, `OutboxEvent.topic`, `OutboxEvent.messageKey`, `OutboxEvent.eventType`, `OutboxEvent.payloadJson`, `OutboxEvent.status`, `OutboxEvent.attempts`, `OutboxEvent.lastError`, `OutboxEvent.createdAt`, `OutboxEvent.publishedAt`), `OutboxEventRepository` e `OutboxRelayService` (`@Scheduled` + `@SchedulerLock`) em `scheduling-service` e `integration-service`
- [ ] T014 [US3] Integrar gravação atômica de `OutboxEvent` em `AgendamentoService`/`CertificadoService`/`SagaPublisher` (`scheduling-service`) e `CalibrationBookingService`/`CertificatePollingService`/`IntegrationPublisher` (`integration-service`), e adicionar callback `.whenComplete(...)` registrando `log.error` + métrica `fabrica.kafka.publish.errors` em todos os 4 publishers (`iam`, `equipment`, `scheduling`, `integration`)
- [ ] T015 [US3] Configurar `DefaultErrorHandler` com `FixedBackOff` + `DeadLetterPublishingRecoverer` (`<topic>.DLT`) em `KafkaConfig` de `scheduling-service` e `integration-service`, removendo o `try/catch` que engolia exceções em `CqrsSnapshotConsumer`, `IntegrationEventConsumer` e `SchedulingCommandsConsumer`
- [ ] T016 [US3] Implementar proteção de ordem temporal comparando `payload.updatedAt` contra `snap.getUpdatedAt()` nos 4 handlers de `SnapshotSyncService` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/SnapshotSyncService.java`

---

## Phase 5: User Story 4 & User Story 5 - Segurança Prod, CORS, RBAC, ShedLock, Dockerfiles e CI (Priority: P1/P2)

**Goal**: Configurar CORS nos 4 `SecurityConfig`, RBAC `ADMINISTRADOR` em `/monitoramento/executar` e `/integracoes/sincronizar`, `ShedLockConfig` JDBC em `scheduling` e `integration`, `application-prod.yml` *fail-fast* nos 4 serviços, 4 `Dockerfile` multi-stage non-root e `.github/workflows/ci.yml`.

**Independent Test**: Executar testes de CORS preflight `OPTIONS`, RBAC `403` para `INSTRUMENTADOR` em `/monitoramento/executar` e `/integracoes/sincronizar`, e validação estrutural de `application-prod.yml`, `Dockerfile` e `.github/workflows/ci.yml`.

### Tests for User Story 4 & 5 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T017 [P] [US4] Escrever `SecurityAndInfraHardeningTest` validando: (1) `403` para `INSTRUMENTADOR` em `POST /api/v1/monitoramento/executar`, (2) CORS preflight `OPTIONS` com origem permitida, (3) `application-prod.yml` nos 4 serviços sem fallback de `JWT_SECRET`/`DB_PASSWORD` com `ddl-auto: validate`, `flyway.enabled: true` e `jwt.expiration: 900000` no IAM, (4) `@SchedulerLock` nos schedulers, (5) 4 `Dockerfile` multi-stage non-root e `.github/workflows/ci.yml` em `scheduling-service/src/test/java/com/fabrica/scheduling/hardening/SecurityAndInfraHardeningTest.java`

### Implementation for User Story 4 & 5

- [ ] T018 [P] [US4] Configurar CORS (`app.cors.allowed-origins`) nos 4 `SecurityConfig`, restringir `POST /api/v1/monitoramento/executar` (`scheduling-service`) e `POST /api/v1/integracoes/sincronizar` (`integration-service`) a `hasRole("ADMINISTRADOR")`, e habilitar `ShedLockConfig` (`@EnableSchedulerLock` + `JdbcTemplateLockProvider`) + `@SchedulerLock` nos schedulers de `VencimentoMonitorService` e `CertificatePollingService`
- [ ] T019 [P] [US4] Criar `application-prod.yml` *fail-fast* nos 4 microserviços (sem fallback de `JWT_SECRET`/`DB_PASSWORD`/`IAM_SEED_ADMIN_PASSWORD`, `ddl-auto: validate`, `spring.flyway.enabled: true`, `jwt.expiration: 900000` no IAM) e configurar `spring.flyway.enabled: false` nos 4 `src/test/resources/application.yml` e `spring.flyway.enabled: ${FLYWAY_ENABLED:true}` nos 4 `src/main/resources/application.yml`
- [ ] T020 [P] [US5] Criar `Dockerfile` multi-stage (Maven build + `eclipse-temurin:21-jre-alpine`, usuário non-root `fabrica`, `HEALTHCHECK`) em `iam-service/Dockerfile`, `equipment-service/Dockerfile`, `scheduling-service/Dockerfile` e `integration-service/Dockerfile`, e criar pipeline CI em `.github/workflows/ci.yml`

---

## Phase 6: Polish & Verification

**Purpose**: Execução completa do monorepo (`fabrica-platform-common` + 4 microserviços), validação dos Docker Composes e atualização final da documentação empírica no TCC.

- [ ] T021 Executar `mvn test -B` em todo o monorepo (`fabrica-platform-common`, `iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) e validar `docker compose config -q` nos 3 arquivos Compose
- [ ] T022 Atualizar documentação empírica da implementação de `006-hardening-arquitetural-producao` em `tcc1/Documentos auxiliares/` (`01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md`, `05-comparativo-antes-vs-sdd.md` e status `Aceito` em `ADR-006`)
