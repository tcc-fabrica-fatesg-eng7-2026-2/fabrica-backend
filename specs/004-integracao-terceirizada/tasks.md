# Tasks: Camada Anticorrupção de Integração com a Empresa Terceirizada e Coleta Automática de Certificados

**Input**: Design documents from `/specs/004-integracao-terceirizada/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/integration-openapi.yaml`, `contracts/integration-events.json`, `quickstart.md`

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated tests written and verified failing before production code.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`, `[US2]`, `[US3]`, `[US4]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup (New Maven Submodule & Configuration)

**Purpose**: Registrar `integration-service` no POM pai multi-módulo, criar `integration-service/pom.xml`, classe principal `@EnableScheduling` e perfis `dev` (PostgreSQL `integration_db` + Kafka + Metrika) e `test` (H2 `MODE=PostgreSQL` + EmbeddedKafka + `FakeMetrikaServer`).

- [ ] T001 Adicionar `<module>integration-service</module>` ao POM agregador raiz em `pom.xml` e criar `integration-service/pom.xml` herdando `com.fabrica:fabrica-backend` com `web` (`RestClient`), `data-jpa`, `security`, `validation`, `spring-kafka`, `jjwt`, `postgresql` (`runtime`), `h2` (`test`), `spring-security-test` e `spring-kafka-test` em `integration-service/pom.xml`
- [ ] T002 [P] Criar `IntegrationApplication` com `@SpringBootApplication`, `@EnableScheduling` e `@EnableConfigurationProperties(MetrikaProperties.class)` em `integration-service/src/main/java/com/fabrica/integration/IntegrationApplication.java`
- [ ] T003 [P] Criar `MetrikaProperties` (`baseUrl`, `username`, `password`, `defaultClientId`, `defaultTipoEquipamentoId`, `defaultFabricanteId`, `classificacaoPadrao`, `maxRetries`, `retryDelayMs`, `connectTimeoutMs`, `readTimeoutMs`) em `integration-service/src/main/java/com/fabrica/integration/config/MetrikaProperties.java`
- [ ] T004 [P] Configurar datasource PostgreSQL (`integration_db`), porta `8084`, Kafka, JWT secret, propriedades `integration.metrika.*` e cron de polling em `integration-service/src/main/resources/application.yml` e perfil de testes H2 (`MODE=PostgreSQL`), `integration.kafka.enabled=false`, `integration.polling.enabled=false` e `retryDelayMs` reduzido em `integration-service/src/test/resources/application.yml`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Núcleo de domínio (enums, 4 entidades JPA, 4 repositórios), segurança JWT stateless + RFC 7807, health check, infraestrutura Kafka produtor/consumidor e helpers de teste (`FakeMetrikaServer` + `TestJwtFactory`).

**⚠️ CRITICAL**: Nenhuma User Story deve iniciar antes da conclusão desta fase.

- [ ] T005 [P] Criar enums `StatusIntegracao` (`PENDENTE`, `AGENDADA`, `CERTIFICADO_COLETADO`, `FALHA_ENVIO`) e `TipoOperacaoIntegracao` (`BOOKING_SENT`, `BOOKING_FAILED`, `POLLING_CHECK`, `CERTIFICATE_COLLECTED`, `POLLING_ERROR`, `ERP_EXPORT_AUDIT`) conforme `data-model.md` (`IntegracaoCalibracao.status`, `LogIntegracao.tipoOperacao`) em `integration-service/src/main/java/com/fabrica/integration/domain/`
- [ ] T006 [P] Criar exceções (`AccessScopeDeniedException`, `MetrikaClientException`) e `GlobalExceptionHandler` retornando `ProblemDetail` (`application/problem+json`, RFC 7807) sem nunca vazar credenciais ou tokens externos em `integration-service/src/main/java/com/fabrica/integration/exception/` e `integration-service/src/main/java/com/fabrica/integration/client/MetrikaClientException.java`
- [ ] T007 [P] Implementar `AuthenticatedActor`, `JwtTokenValidator`, `JwtAuthenticationFilter` e `SecurityConfig` (liberando `/api/v1/health`, protegendo `/api/v1/**` com `401`/`403` em `application/problem+json` e isolamento por `filialId`) em `integration-service/src/main/java/com/fabrica/integration/security/`
- [ ] T008 [P] Criar `PageResponse<T>`, `HealthResponse` e `HealthController` (`GET /api/v1/health`) conforme `contracts/integration-openapi.yaml` em `integration-service/src/main/java/com/fabrica/integration/dto/` e `integration-service/src/main/java/com/fabrica/integration/controller/HealthController.java`
- [ ] T009 [P] Criar infraestrutura Kafka `IntegrationTopic` (`scheduling.calibration.commands`, `scheduling.calibration.events`, `integration.calibration.events`, `integration.calibration.dlq`), `IntegrationEnvelope`, `IntegrationMessage`, `KafkaConfig` (produtor JSON sem type headers + consumidor `StringDeserializer` resiliente) e `IntegrationPublisher` (`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)`) conforme `contracts/integration-events.json` em `integration-service/src/main/java/com/fabrica/integration/messaging/` e `integration-service/src/main/java/com/fabrica/integration/config/KafkaConfig.java`
- [ ] T010 Criar as 4 entidades JPA e 4 repositórios com todas as restrições canônicas de `data-model.md`:
  - `IntegracaoCalibracao` (`IntegracaoCalibracao.id`, `IntegracaoCalibracao.agendamentoId`, `IntegracaoCalibracao.filialId`, `IntegracaoCalibracao.instrumentoId`, `IntegracaoCalibracao.instrumentoTag`, `IntegracaoCalibracao.externalEquipmentId`, `IntegracaoCalibracao.externalCalibrationId`, `IntegracaoCalibracao.status`, `IntegracaoCalibracao.tentativas`, `IntegracaoCalibracao.ultimoErro`, `IntegracaoCalibracao.numeroCertificadoColetado`, `IntegracaoCalibracao.ultimaConsultaEm`, `IntegracaoCalibracao.coletadoEm`, `IntegracaoCalibracao.createdAt`, `IntegracaoCalibracao.updatedAt`) com índices `idx_integ_status` e `idx_integ_filial_status`
  - `MapeamentoEquipamentoExterno` (`MapeamentoEquipamentoExterno.instrumentoId`, `MapeamentoEquipamentoExterno.filialId`, `MapeamentoEquipamentoExterno.tag`, `MapeamentoEquipamentoExterno.externalEquipmentId`, `MapeamentoEquipamentoExterno.updatedAt`)
  - `LogIntegracao` (`LogIntegracao.id`, `LogIntegracao.filialId`, `LogIntegracao.agendamentoId`, `LogIntegracao.tipoOperacao`, `LogIntegracao.sucesso`, `LogIntegracao.codigoStatusExterno`, `LogIntegracao.mensagem`, `LogIntegracao.ocorridoEm`)
  - `EventoProcessado` (`EventoProcessado.eventId`, `EventoProcessado.eventType`, `EventoProcessado.processedAt`) e repositórios correspondentes em `integration-service/src/main/java/com/fabrica/integration/domain/` e `integration-service/src/main/java/com/fabrica/integration/repository/`
- [ ] T011 [P] Criar helpers de teste `TestJwtFactory` e `FakeMetrikaServer` (usando `com.sun.net.httpserver.HttpServer` nativo do JDK 21 simulando `/api/v1/auth/token`, `/api/v1/equipamentos`, `/api/v1/calibracoes`, `/api/v1/calibracoes/{id}`, expiração de token `401`, erro transitório `503`, `Idempotency-Key` e controle de `situacao`/`certificado`) em `integration-service/src/test/java/com/fabrica/integration/support/`

**Checkpoint**: Fundação do `integration-service` pronta — User Stories 1 a 4 podem ser testadas (RED) e implementadas (GREEN).

---

## Phase 3: User Story 1 - Abertura Automatizada de Calibrações na Empresa Terceirizada (Priority: P1) 🎯 MVP

**Goal**: Implementar o cliente ACL Metrika (`MetrikaApiClient`) com autenticação/reautenticação automática `401`, retries em falhas transitórias (`5xx`/timeout), resolução/cadastro automático de equipamento pela TAG, abertura idempotente de calibração (`Idempotency-Key`) e serviço de booking (`CalibrationBookingService`) que consome `BookExternalCalibrationCommand`, persiste `IntegracaoCalibracao`/`MapeamentoEquipamentoExterno`/`LogIntegracao` sanitizado e publica `BookingSucceeded` ou `BookingFailed` + `BookingDeadLetter` (`integration.calibration.dlq`).

**Independent Test**: Executar `MetrikaApiClientTest` contra `FakeMetrikaServer` e os cenários de booking (sucesso, duplicidade idempotente, falha + DLQ e reenvio) em `IntegrationSagaEndToEndTest`.

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T012 [P] [US1] Escrever `MetrikaApiClientTest` contra `FakeMetrikaServer` cobrindo: cache de token JWT em memória, renovação transparente quando o token expira (`401`), retentativa automática com backoff em falha transitória (`503`), pesquisa de equipamento existente pela TAG e cadastro automático quando inexistente, abertura de calibração enviando `Idempotency-Key`, leitura de status de calibração (`situacao=99` + `certificado` preenchido vs. `situacao=99` sem `certificado`) e garantia de ausência de senha/token em exceções (FR-002, FR-003, FR-004, FR-008, SC-005) em `integration-service/src/test/java/com/fabrica/integration/client/MetrikaApiClientTest.java`

### Implementation for User Story 1

- [ ] T013 [P] [US1] Criar DTO interno `MetrikaCalibrationStatus` e implementar `MetrikaApiClient` com Spring `RestClient`, cache thread-safe de Bearer token em memória, reautenticação automática em `401`, retries configuráveis em erros `5xx`/rede, resolução/cadastro de equipamento (`GET/POST /api/v1/equipamentos`), abertura de calibração com `Idempotency-Key` (`POST /api/v1/calibracoes`), consulta de status (`GET /api/v1/calibracoes/{id}`) e sanitização de mensagens de erro em `integration-service/src/main/java/com/fabrica/integration/client/MetrikaCalibrationStatus.java` e `integration-service/src/main/java/com/fabrica/integration/client/MetrikaApiClient.java`
- [ ] T014 [US1] Implementar `CalibrationBookingService` (controle de idempotência por `EventoProcessado` e `agendamentoId`, reaproveitamento de `MapeamentoEquipamentoExterno`, suporte a reenvio após `FALHA_ENVIO` incrementando `tentativas`, auditoria sanitizada em `LogIntegracao`, publicação de `BookingSucceeded` ou `BookingFailed` em `integration.calibration.events` e `BookingDeadLetter` em `integration.calibration.dlq`) em `integration-service/src/main/java/com/fabrica/integration/service/CalibrationBookingService.java`

---

## Phase 4: User Story 2 - Rotina em Segundo Plano (Polling) para Coleta Automática de Certificados (Priority: P1) 🎯 MVP

**Goal**: Implementar `CertificatePollingService` (`@Scheduled` + invocação sob demanda) consultando todas as integrações em `StatusIntegracao.AGENDADA`, atualizando `ultimaConsultaEm`, isolando falhas por item no lote (`POLLING_ERROR`), tratando `situacao == 99` sem número de certificado como pendente, e ao identificar certificado válido atualizar para `CERTIFICADO_COLETADO` (`numeroCertificadoColetado`, `coletadoEm`), auditar `CERTIFICATE_COLLECTED` e emitir `CertificateCollected` uma única vez.

**Independent Test**: Executar os cenários de polling de `IntegrationSagaEndToEndTest` e `POST /api/v1/integracoes/sincronizar` em `IntegracaoControllerTest` validando item pendente, item concluído sem certificado, item com erro isolado no lote, coleta única sem reemissão em ciclos seguintes e resumo quantitativo.

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T015 [P] [US2] Escrever `IntegrationSagaEndToEndTest` com `@EmbeddedKafka` + `FakeMetrikaServer` cobrindo fim a fim: (US1) consumo de `BookExternalCalibrationCommand` → cadastro/lookup de equipamento + abertura → `BookingSucceeded` + idempotência em reentrega duplicada; (US1) falha externa definitiva → `FALHA_ENVIO` + `BookingFailed` + `BookingDeadLetter` em `integration.calibration.dlq` + reenvio posterior incrementando `tentativas` → `BookingSucceeded`; (US2) ciclo de polling com 1 calibração pendente, 1 finalizada sem certificado, 1 com erro isolado e 1 finalizada com certificado → apenas a válida gera `CertificateCollected` (`CERTIFICADO_COLETADO`) e não duplica em novo ciclo; (US4) consumo idempotente (com reentrega duplicada) de `CalibrationConcluded` → registro único de `LogIntegracao(ERP_EXPORT_AUDIT)` em `integration-service/src/test/java/com/fabrica/integration/messaging/IntegrationSagaEndToEndTest.java`

### Implementation for User Story 2

- [ ] T016 [P] [US2] Criar `SincronizacaoResumoResponse` conforme `contracts/integration-openapi.yaml` em `integration-service/src/main/java/com/fabrica/integration/dto/SincronizacaoResumoResponse.java`
- [ ] T017 [US2] Implementar `CertificatePollingService` (`@Scheduled` condicionado por `integration.polling.enabled` + método `sincronizarCertificados()`), garantindo atualização de `ultimaConsultaEm`, isolamento transacional/excepcional por item no lote (`POLLING_CHECK`, `POLLING_ERROR`, `CERTIFICATE_COLLECTED`), ignorando registros com `situacao == 99` e `certificado` vazio, evitando duplicidade após `CERTIFICADO_COLETADO` e publicando `CertificateCollected` em `integration.calibration.events` em `integration-service/src/main/java/com/fabrica/integration/service/CertificatePollingService.java`

---

## Phase 5: User Story 3 & User Story 4 - Observabilidade Multi-Filial, Disparo Manual e Auditoria ERP (Priority: P2/P3)

**Goal**: Expor `GET /api/v1/health` (público < 1s), `GET /api/v1/integracoes/status`, `GET /api/v1/integracoes/logs` e `POST /api/v1/integracoes/sincronizar` com segurança JWT stateless, isolamento multi-filial e RFC 7807; consumir `BookExternalCalibrationCommand` e `CalibrationConcluded` via `SchedulingCommandsConsumer` e registrar auditoria ERP idempotente em `ErpAuditService`.

**Independent Test**: Executar `HealthControllerTest`, `IntegracaoControllerTest` e o cenário US4 de `IntegrationSagaEndToEndTest`.

### Tests for User Story 3 & 4 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T018 [P] [US3] Escrever `HealthControllerTest` validando `GET /api/v1/health` público respondendo `200 OK` (`status=UP`, `service=integration-service`) em < 1s (FR-013, SC-005) em `integration-service/src/test/java/com/fabrica/integration/controller/HealthControllerTest.java`
- [ ] T019 [P] [US3] Escrever `IntegracaoControllerTest` cobrindo autenticação obrigatória (`401` RFC 7807 sem token), `GET /api/v1/integracoes/status` (filtros `filialId`/`agendamentoId`/`status`, paginação, isolamento multi-filial `403` vs. admin global), `GET /api/v1/integracoes/logs` (filtros `filialId`/`agendamentoId`/`tipoOperacao`/`sucesso`, verificação de sanitização sem senhas/tokens, isolamento multi-filial `403`) e `POST /api/v1/integracoes/sincronizar` (execução sob demanda retornando `SincronizacaoResumoResponse`) em `integration-service/src/test/java/com/fabrica/integration/controller/IntegracaoControllerTest.java`

### Implementation for User Story 3 & 4

- [ ] T020 [P] [US3] Criar DTOs `IntegracaoCalibracaoResponse` e `LogIntegracaoResponse` conforme `contracts/integration-openapi.yaml` em `integration-service/src/main/java/com/fabrica/integration/dto/`
- [ ] T021 [US3] Implementar `IntegracaoQueryService` (listagens paginadas filtradas com enforcement multi-filial usando `AuthenticatedActor`) e `IntegracaoController` (`GET /api/v1/integracoes/status`, `GET /api/v1/integracoes/logs`, `POST /api/v1/integracoes/sincronizar`) em `integration-service/src/main/java/com/fabrica/integration/service/IntegracaoQueryService.java` e `integration-service/src/main/java/com/fabrica/integration/controller/IntegracaoController.java`
- [ ] T022 [US4] Implementar `ErpAuditService` (consumo idempotente via `EventoProcessado` de `CalibrationConcluded` gravando `LogIntegracao` com `tipoOperacao = ERP_EXPORT_AUDIT` e status auditável `PENDENTE_ERP_V2`) e `SchedulingCommandsConsumer` (`@KafkaListener` nos tópicos `scheduling.calibration.commands` e `scheduling.calibration.events` roteando `BookExternalCalibrationCommand` e `CalibrationConcluded` com `ObjectMapper`) em `integration-service/src/main/java/com/fabrica/integration/service/ErpAuditService.java` e `integration-service/src/main/java/com/fabrica/integration/messaging/SchedulingCommandsConsumer.java`

---

## Phase 6: Polish & Verification

**Purpose**: Execução da suíte completa do monorepo (todos os 4 microserviços), conferência de segurança/quickstart e fechamento final da documentação empírica do TCC.

- [ ] T023 Executar `mvn test -B` em todo o monorepo (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) validando 100% de passagem sem falhas ou skips
- [ ] T024 Atualizar registros finais da conclusão das 4 specs (4/4) em `tcc1/Documentos auxiliares/` (`01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md`, `05-comparativo-antes-vs-sdd.md`)

---

## Dependencies & Execution Order

- **Setup (Phase 1: T001–T004)** → **Foundational (Phase 2: T005–T011)** → **User Stories (Phases 3–5: T012–T022)** → **Polish (Phase 6: T023–T024)**.
- Dentro de cada User Story: testes (`T012`, `T015`, `T018`, `T019`) são escritos e verificados em falha (RED) antes do código de produção correspondente (GREEN).
- `T014` (`CalibrationBookingService`) depende de `T010` e `T013` (`MetrikaApiClient`).
- `T017` (`CertificatePollingService`) depende de `T010`, `T013` e `T016`.
- `T021` (`IntegracaoController`) depende de `T010`, `T017` e `T020`.
- `T022` (`ErpAuditService` e `SchedulingCommandsConsumer`) depende de `T010`, `T014` e fecha o circuito Kafka completo para `T015`.
