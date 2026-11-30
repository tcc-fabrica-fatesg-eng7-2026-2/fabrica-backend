# Tasks: Agendamento de Calibrações, Orquestração de Ciclo de Vida e Gestão de Certificados

**Input**: Design documents from `/specs/003-agendamento-certificados/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/scheduling-openapi.yaml`, `contracts/scheduling-events.json`, `quickstart.md`

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated tests written and verified failing before production code.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`, `[US2]`, `[US3]`, `[US4]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup (New Maven Submodule & Configuration)

**Purpose**: Registrar `scheduling-service` no POM pai multi-módulo, criar `scheduling-service/pom.xml`, classe principal `@EnableScheduling` e perfis `dev` (PostgreSQL `scheduling_db` + Kafka) e `test` (H2 `MODE=PostgreSQL` + EmbeddedKafka).

- [ ] T001 Adicionar `<module>scheduling-service</module>` ao POM agregador raiz em `pom.xml` e criar `scheduling-service/pom.xml` herdando `com.fabrica:fabrica-backend` com `web`, `data-jpa`, `security`, `validation`, `spring-kafka`, `jjwt`, `postgresql` (`runtime`), `h2` (`test`), `spring-security-test` e `spring-kafka-test` em `scheduling-service/pom.xml`
- [ ] T002 [P] Criar `SchedulingApplication` com `@SpringBootApplication` e `@EnableScheduling` em `scheduling-service/src/main/java/com/fabrica/scheduling/SchedulingApplication.java`
- [ ] T003 [P] Configurar datasource PostgreSQL (`scheduling_db`), Kafka, JWT secret, janela `scheduling.monitor.dias-antecedencia=30` e cron em `scheduling-service/src/main/resources/application.yml` e perfil de testes H2 (`MODE=PostgreSQL`) + EmbeddedKafka (`scheduling.kafka.enabled=false`, `scheduling.monitor.enabled=false` por padrão) em `scheduling-service/src/test/resources/application.yml`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Núcleo de domínio (enums, 7 entidades JPA, 7 repositórios), segurança JWT stateless + RFC 7807, health check, infraestrutura Kafka produtor/consumidor e `TestJwtFactory`.

**⚠️ CRITICAL**: Nenhuma User Story deve iniciar antes da conclusão desta fase.

- [ ] T004 [P] Criar enums `SituacaoPrazo`, `TipoOrigemAgendamento`, `StatusAgendamento` e `StatusValidacaoCertificado` conforme `data-model.md` (`AgendamentoCalibracao.tipoOrigem`, `AgendamentoCalibracao.status`, `CertificadoCalibracao.statusValidacao`) em `scheduling-service/src/main/java/com/fabrica/scheduling/domain/`
- [ ] T005 [P] Criar exceções de domínio (`AccessScopeDeniedException`, `BusinessRuleViolationException`, `ResourceNotFoundException`) e `GlobalExceptionHandler` retornando `ProblemDetail` (`application/problem+json`, RFC 7807) em `scheduling-service/src/main/java/com/fabrica/scheduling/exception/GlobalExceptionHandler.java`
- [ ] T006 [P] Implementar `AuthenticatedActor`, `JwtTokenValidator`, `JwtAuthenticationFilter` e `SecurityConfig` (liberando `/api/v1/health`, protegendo `/api/v1/**` com `401`/`403` em `application/problem+json`) em `scheduling-service/src/main/java/com/fabrica/scheduling/security/`
- [ ] T007 [P] Criar `PageResponse<T>`, `HealthResponse` e `HealthController` (`GET /api/v1/health`) em `scheduling-service/src/main/java/com/fabrica/scheduling/controller/HealthController.java`
- [ ] T008 [P] Criar infraestrutura Kafka `SchedulingTopic`, `SagaEnvelope`, `SagaMessage`, `KafkaConfig` (produtor JSON + consumidor `StringDeserializer` resiliente) e `SagaPublisher` (`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)`) conforme `contracts/scheduling-events.json` em `scheduling-service/src/main/java/com/fabrica/scheduling/messaging/` e `scheduling-service/src/main/java/com/fabrica/scheduling/config/KafkaConfig.java`
- [ ] T009 Criar as 7 entidades JPA e 7 repositórios com todas as restrições canônicas de `data-model.md`:
  - `InstrumentoSnapshot` (`InstrumentoSnapshot.id`, `InstrumentoSnapshot.filialId`, `InstrumentoSnapshot.departamentoId`, `InstrumentoSnapshot.departamentoNome`, `InstrumentoSnapshot.terceirizadaPadraoId`, `InstrumentoSnapshot.tag`, `InstrumentoSnapshot.nome`, `InstrumentoSnapshot.localizacao`, `InstrumentoSnapshot.unidadeMedida`, `InstrumentoSnapshot.classificacao`, `InstrumentoSnapshot.equipamentoCritico`, `InstrumentoSnapshot.frequencia`, `InstrumentoSnapshot.periodicidadeDias`, `InstrumentoSnapshot.agendamentoAutomatico`, `InstrumentoSnapshot.ativo`, `InstrumentoSnapshot.dataUltimaCalibracao`, `InstrumentoSnapshot.dataProximaCalibracao`, `InstrumentoSnapshot.ultimoNumeroCertificado`, `InstrumentoSnapshot.updatedAt`)
  - `DepartamentoSnapshot` (`DepartamentoSnapshot.id`, `DepartamentoSnapshot.filialId`, `DepartamentoSnapshot.nome`, `DepartamentoSnapshot.ativo`, `DepartamentoSnapshot.updatedAt`)
  - `TerceirizadaSnapshot` (`TerceirizadaSnapshot.id`, `TerceirizadaSnapshot.nome`, `TerceirizadaSnapshot.cnpj`, `TerceirizadaSnapshot.codigoExterno`, `TerceirizadaSnapshot.ativo`, `TerceirizadaSnapshot.updatedAt`)
  - `InstrumentadorSnapshot` (`InstrumentadorSnapshot.id`, `InstrumentadorSnapshot.nome`, `InstrumentadorSnapshot.matricula`, `InstrumentadorSnapshot.email`, `InstrumentadorSnapshot.login`, `InstrumentadorSnapshot.role`, `InstrumentadorSnapshot.filialId`, `InstrumentadorSnapshot.ativo`, `InstrumentadorSnapshot.updatedAt`)
  - `AgendamentoCalibracao` (`AgendamentoCalibracao.id`, `AgendamentoCalibracao.filialId`, `AgendamentoCalibracao.instrumentoId`, `AgendamentoCalibracao.terceirizadaId`, `AgendamentoCalibracao.tipoOrigem`, `AgendamentoCalibracao.status`, `AgendamentoCalibracao.dataPrevista`, `AgendamentoCalibracao.aprovadoPorInstrumentadorId`, `AgendamentoCalibracao.aprovadoEm`, `AgendamentoCalibracao.externalCalibrationId`, `AgendamentoCalibracao.externalEquipmentId`, `AgendamentoCalibracao.motivoFalha`, `AgendamentoCalibracao.motivoCancelamento`, `AgendamentoCalibracao.observacao`, `AgendamentoCalibracao.createdAt`, `AgendamentoCalibracao.updatedAt`)
  - `CertificadoCalibracao` (`CertificadoCalibracao.id`, `CertificadoCalibracao.filialId`, `CertificadoCalibracao.agendamentoId`, `CertificadoCalibracao.instrumentoId`, `CertificadoCalibracao.numeroCertificado`, `CertificadoCalibracao.numeroCertificadoAnterior`, `CertificadoCalibracao.dataCalibracao`, `CertificadoCalibracao.dataEmissaoCertificado`, `CertificadoCalibracao.conformidadeExterna`, `CertificadoCalibracao.urlPdfExterno`, `CertificadoCalibracao.erroMaximoEncontrado`, `CertificadoCalibracao.pontoMaiorErro`, `CertificadoCalibracao.erro`, `CertificadoCalibracao.erroMaximoAceitavel`, `CertificadoCalibracao.unidadeMedida`, `CertificadoCalibracao.requerCorrecao`, `CertificadoCalibracao.statusValidacao`, `CertificadoCalibracao.validadoPorInstrumentadorId`, `CertificadoCalibracao.validadoPorNome`, `CertificadoCalibracao.validadoEm`, `CertificadoCalibracao.observacao`, `CertificadoCalibracao.createdAt`, `CertificadoCalibracao.updatedAt`)
  - `EventoProcessado` (`EventoProcessado.eventId`, `EventoProcessado.eventType`, `EventoProcessado.processedAt`) e repositórios correspondentes em `scheduling-service/src/main/java/com/fabrica/scheduling/domain/` e `scheduling-service/src/main/java/com/fabrica/scheduling/repository/`
- [ ] T010 [P] Criar helper `TestJwtFactory` em `scheduling-service/src/test/java/com/fabrica/scheduling/support/TestJwtFactory.java`

**Checkpoint**: Fundação do `scheduling-service` pronta — User Stories 1 a 4 podem ser testadas (RED) e implementadas (GREEN).

---

## Phase 3: User Story 1 - Sincronização de Referências e Painel de Vencimentos (Priority: P1) 🎯 MVP

**Goal**: Sincronizar snapshots CQRS de forma idempotente, permitir definir cronograma inicial (`PUT /api/v1/instrumentos/{id}/cronograma`) e consultar o painel de vencimentos (`GET /api/v1/painel/vencimentos`) classificando `NO_PRAZO`, `CALIBRAR`, `ATRASADO` e `SEM_CRONOGRAMA`.

**Independent Test**: Executar `HealthControllerTest` e `PainelAndMonitorControllerTest` (seção painel + cronograma) validando cálculo automático de `dataProximaCalibracao`, classificação de `situacaoPrazo`, filtros e isolamento multi-filial.

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T011 [P] [US1] Escrever `HealthControllerTest` validando `GET /api/v1/health` público < 1s em `scheduling-service/src/test/java/com/fabrica/scheduling/controller/HealthControllerTest.java`
- [ ] T012 [P] [US1] Escrever `PainelAndMonitorControllerTest` cobrindo `PUT /api/v1/instrumentos/{id}/cronograma` (cálculo automático `dataUltimaCalibracao + periodicidadeDias`), `GET /api/v1/painel/vencimentos` (`NO_PRAZO`, `CALIBRAR`, `ATRASADO`, `SEM_CRONOGRAMA`, filtros por filial/departamento/status/q, isolamento multi-filial `403`) e `POST /api/v1/monitoramento/executar` (US2: automático com terceirizada → `SOLICITACAO_ENVIADA`, automático sem terceirizada → `PENDENTE_APROVACAO`, manual → `PENDENTE_APROVACAO`, sem duplicidade em reexecução) em `scheduling-service/src/test/java/com/fabrica/scheduling/controller/PainelAndMonitorControllerTest.java`

### Implementation for User Story 1

- [ ] T013 [P] [US1] Criar DTOs `UpdateCronogramaRequest`, `PainelVencimentoItemResponse` e `MonitoramentoExecucaoResponse` conforme `contracts/scheduling-openapi.yaml` em `scheduling-service/src/main/java/com/fabrica/scheduling/dto/`
- [ ] T014 [US1] Implementar `SnapshotSyncService` (upsert idempotente via `EventoProcessado` de `InstrumentoSnapshot`, `DepartamentoSnapshot`, `TerceirizadaSnapshot` e `InstrumentadorSnapshot`, preservando `dataUltimaCalibracao`/`dataProximaCalibracao`/`ultimoNumeroCertificado` existentes) em `scheduling-service/src/main/java/com/fabrica/scheduling/service/SnapshotSyncService.java`
- [ ] T015 [US1] Implementar `PainelVencimentoService` e `PainelVencimentoController` expondo `GET /api/v1/painel/vencimentos` e `PUT /api/v1/instrumentos/{instrumentoId}/cronograma` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/PainelVencimentoService.java` e `scheduling-service/src/main/java/com/fabrica/scheduling/controller/PainelVencimentoController.java`

---

## Phase 4: User Story 2 - Monitoramento de Prazos, Aprovação e Agendamentos (Priority: P1) 🎯 MVP

**Goal**: Entregar rotina de monitoramento `@Scheduled` + endpoint `/api/v1/monitoramento/executar`, criação manual avulsa, aprovação (`PENDENTE_APROVACAO → SOLICITACAO_ENVIADA`), cancelamento, reenvio pós-falha (`FALHA_INTEGRACAO → SOLICITACAO_ENVIADA`), bloqueio de duplicidade de agendamento aberto e validação rigorosa da máquina de estados.

**Independent Test**: Executar `AgendamentoControllerTest` e a seção de monitoramento de `PainelAndMonitorControllerTest`.

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T016 [P] [US2] Escrever `AgendamentoControllerTest` cobrindo `POST /api/v1/agendamentos` (manual, bloqueio de duplicidade `409`), `GET /api/v1/agendamentos` (filtros/paginação + multi-filial `403`), `POST /{id}/aprovar` (avanço para `SOLICITACAO_ENVIADA`, exigência de terceirizada, erro `409` em estado inválido), `POST /{id}/cancelar` (`CONCLUIDO` bloqueado com `409`) e `POST /{id}/reenviar` (`FALHA_INTEGRACAO → SOLICITACAO_ENVIADA`) em `scheduling-service/src/test/java/com/fabrica/scheduling/controller/AgendamentoControllerTest.java`

### Implementation for User Story 2

- [ ] T017 [P] [US2] Criar DTOs `CreateAgendamentoRequest`, `AprovarAgendamentoRequest`, `CancelarAgendamentoRequest` e `AgendamentoResponse` conforme `contracts/scheduling-openapi.yaml` em `scheduling-service/src/main/java/com/fabrica/scheduling/dto/`
- [ ] T018 [US2] Implementar `AgendamentoService` (criação manual, listagem/detalhe com multi-filial, aprovação, cancelamento, reenvio, validação de máquina de estados e publicação de `BookExternalCalibrationCommand` em `scheduling.calibration.commands`) e `AgendamentoController` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/AgendamentoService.java` e `scheduling-service/src/main/java/com/fabrica/scheduling/controller/AgendamentoController.java`
- [ ] T019 [US2] Implementar `VencimentoMonitorService` (`@Scheduled` + execução sob demanda, fallback para `PENDENTE_APROVACAO` quando sem terceirizada padrão, prevenção de duplicidade) e `MonitoramentoController` (`POST /api/v1/monitoramento/executar`) em `scheduling-service/src/main/java/com/fabrica/scheduling/service/VencimentoMonitorService.java` e `scheduling-service/src/main/java/com/fabrica/scheduling/controller/MonitoramentoController.java`

---

## Phase 5: User Story 3 & User Story 4 - Orquestração Saga, Certificados e Validação Técnica (Priority: P1/P2)

**Goal**: Consumir de forma idempotente eventos CQRS e eventos da Saga (`BookingSucceeded`, `BookingFailed`, `CertificateCollected`), criar `CertificadoCalibracao` com encadeamento automático de `numeroCertificadoAnterior` e recálculo de `dataProximaCalibracao`, expor consulta e validação técnica imutável (`/api/v1/certificados/{id}/validar`) e emitir `CalibrationConcluded`.

**Independent Test**: Executar `CertificadoControllerTest` e `SchedulingKafkaSagaIntegrationTest` com `@EmbeddedKafka` cobrindo todo o fluxo fim a fim da Saga + idempotência de reentrega.

### Tests for User Story 3 & 4 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T020 [P] [US4] Escrever `CertificadoControllerTest` cobrindo listagem/histórico filtrado por instrumento/status/número, validação técnica `POST /api/v1/certificados/{id}/validar` (`APROVADO`/`REPROVADO`, registro de erros/tolerância/responsável, encerramento do agendamento em `CONCLUIDO`), bloqueio `409` de revalidação após encerramento e isolamento multi-filial `403` em `scheduling-service/src/test/java/com/fabrica/scheduling/controller/CertificadoControllerTest.java`
- [ ] T021 [P] [US3] Escrever `SchedulingKafkaSagaIntegrationTest` com `@EmbeddedKafka` cobrindo: (1) consumo de eventos CQRS (`equipment.instrument.events`, `equipment.department.events`, `equipment.vendor.events`, `iam.technician.events`), (2) emissão de `BookExternalCalibrationCommand` em `scheduling.calibration.commands`, (3) consumo de `BookingFailed` → `FALHA_INTEGRACAO` → `reenviar`, (4) consumo de `BookingSucceeded` → `AGENDADO_TERCEIRIZADA`, (5) consumo idempotente (entrega duplicada) de `CertificateCollected` → criação de certificado encadeado + recálculo de `dataProximaCalibracao` + `AGUARDANDO_VALIDACAO`, (6) validação técnica emitindo `CalibrationConcluded` em `scheduling.calibration.events` em `scheduling-service/src/test/java/com/fabrica/scheduling/messaging/SchedulingKafkaSagaIntegrationTest.java`

### Implementation for User Story 3 & 4

- [ ] T022 [P] [US4] Criar DTOs `ValidarCertificadoRequest` e `CertificadoResponse` conforme `contracts/scheduling-openapi.yaml` em `scheduling-service/src/main/java/com/fabrica/scheduling/dto/`
- [ ] T023 [US3] Implementar `SagaOrchestratorService` (processamento idempotente via `EventoProcessado` de `BookingSucceeded`, `BookingFailed` e `CertificateCollected`, criação de `CertificadoCalibracao` com encadeamento de `numeroCertificadoAnterior` e recálculo de `dataProximaCalibracao`), `CqrsSnapshotConsumer` e `IntegrationEventConsumer` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/SagaOrchestratorService.java` e `scheduling-service/src/main/java/com/fabrica/scheduling/messaging/`
- [ ] T024 [US4] Implementar `CertificadoService` (consulta/histórico multi-filial, validação técnica imutável, encerramento do agendamento em `CONCLUIDO` e publicação de `CalibrationConcluded` em `scheduling.calibration.events`) e `CertificadoController` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/CertificadoService.java` e `scheduling-service/src/main/java/com/fabrica/scheduling/controller/CertificadoController.java`

---

## Phase 6: Polish & Verification

**Purpose**: Execução da suíte completa do monorepo (3 microserviços), conferência do `quickstart.md` e fechamento das métricas no TCC.

- [ ] T025 Executar `mvn test -B` em todo o monorepo (`iam-service`, `equipment-service`, `scheduling-service`) validando 100% de passagem sem falhas ou skips
- [ ] T026 Atualizar registros da implementação da Spec `003` em `tcc1/Documentos auxiliares/` (`01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md`, `05-comparativo-antes-vs-sdd.md`)
