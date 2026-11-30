# Tasks: Fechamento do Fluxo de Calibração, API Gateway e Notificações Externas

**Input**: Design documents from `/specs/007-gateway-notificacoes-fechamento-fluxo/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/spec007-openapi.yaml`, `contracts/spec007-events.json`, `quickstart.md`, `Constitution v1.1.0` + `ADR-007` (aprovados)

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated tests written and verified failing before implementation.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`–`[US7]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup & Governança Multi-Módulo (POM Pai + Bancos + Dependências)

**Purpose**: Registrar os novos módulos `api-gateway` e `notification-service` no POM pai, importar BOM `spring-cloud-dependencies:2023.0.3`, configurar `poi-ooxml:5.2.5` no `equipment-service` e adicionar `notification_db` em `infra/postgres/init-databases.sql`.

- [ ] T001 Atualizar POM agregador raiz `pom.xml` adicionando `<module>api-gateway</module>`, `<module>notification-service</module>`, propriedade `<spring-cloud.version>2023.0.3</spring-cloud.version>`, `<poi.version>5.2.5</poi.version>` e `<dependencyManagement>` de `spring-cloud-dependencies`
- [ ] T002 [P] Atualizar `infra/postgres/init-databases.sql` adicionando `CREATE DATABASE notification_db;` e adicionar dependência `org.apache.poi:poi-ooxml` em `equipment-service/pom.xml`
- [ ] T003 [P] Criar esqueletos de módulo `api-gateway/pom.xml` (`spring-cloud-starter-gateway`, `fabrica-platform-common`, OTel/Actuator, `spring-boot-starter-test`) e `notification-service/pom.xml` (`web`, `data-jpa`, `validation`, `security`, `kafka`, `mail`, `flyway-core`, `postgresql`, `h2` test, `spring-kafka-test`, `fabrica-platform-common`, OTel/Actuator)

---

## Phase 2: User Story 1 - Proxy Autenticado do PDF do Certificado (Priority: P1) 🎯 MVP

**Goal**: Expor `GET /api/v1/integracoes/{agendamentoId}/certificado/pdf` no `integration-service` com validação de JWT + `filialId`, download autenticado no Metrika (`reauth 401` + retry `5xx`), `LogIntegracao(PDF_DOWNLOADED)` e campo `downloadPdfPath` em `CertificadoResponse` no `scheduling-service`.

**Independent Test**: Executar testes de contrato/integração contra `FakeMetrikaServer` verificando `200 application/pdf`, reauth em `401` externo, `403` para outra filial e `404`/`409` quando indisponível.

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T004 [P] [US1] Estender `FakeMetrikaServer` com `GET /api/v1/calibracoes/{id}/certificado` (`application/pdf`, exigindo Bearer válido) e `DELETE /api/v1/calibracoes/{id}` (`204`), e escrever `CertificatePdfAndCancelTest` em `integration-service/src/test/java/com/fabrica/integration/spec007/CertificatePdfAndCancelTest.java` cobrindo `GET /api/v1/integracoes/{agendamentoId}/certificado/pdf` (`200 application/pdf`, `403` multi-filial, `404`/`409` indisponível) e `CancelExternalCalibrationCommand` (`US2`)

### Implementation for User Story 1

- [ ] T005 [P] [US1] Adicionar `TipoOperacaoIntegracao.PDF_DOWNLOADED` e `TipoOperacaoIntegracao.BOOKING_CANCELLED`, `StatusIntegracao.CANCELADA`, e migração `integration-service/src/main/resources/db/migration/V2__cancelamento_indexes.sql`
- [ ] T006 [US1] Implementar `MetrikaApiClient.downloadCertificatePdf(String externalCalibrationId)` em `integration-service/src/main/java/com/fabrica/integration/client/MetrikaApiClient.java`, método `downloadCertificatePdf(UUID agendamentoId, AuthenticatedActor actor)` em `CalibrationBookingService` (registrando `LogIntegracao(PDF_DOWNLOADED)`) e endpoint `GET /api/v1/integracoes/{agendamentoId}/certificado/pdf` em `integration-service/src/main/java/com/fabrica/integration/controller/IntegracaoController.java`
- [ ] T007 [P] [US1] Adicionar `downloadPdfPath` (`/api/v1/integracoes/{agendamentoId}/certificado/pdf`) e `agendamentoCorretivoId` em `scheduling-service/src/main/java/com/fabrica/scheduling/dto/CertificadoResponse.java`

---

## Phase 3: User Story 2 - Propagação de Cancelamento de Agendamento para a Terceirizada (Priority: P1) 🎯 MVP

**Goal**: Propagar `CancelExternalCalibrationCommand` via Outbox ao cancelar agendamentos em `SOLICITACAO_ENVIADA`/`AGENDADO_TERCEIRIZADA`, acionar `DELETE /api/v1/calibracoes/{id}` no Metrika (`204`/`404` idempotente), marcar `IntegracaoCalibracao.status = CANCELADA` (cessando polling) e publicar `BookingCancelled`.

**Independent Test**: Cancelar agendamento em `AGENDADO_TERCEIRIZADA` e validar Outbox + consumo em `integration-service` + `DELETE` no `FakeMetrikaServer` + status `CANCELADA` (excluído do polling) + publicação de `BookingCancelled`.

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T008 [P] [US2] Escrever `Spec007SchedulingFlowTest` em `scheduling-service/src/test/java/com/fabrica/scheduling/spec007/Spec007SchedulingFlowTest.java` cobrindo: (1) gravação de `OutboxEvent` com `CancelExternalCalibrationCommand` ao cancelar `AGENDADO_TERCEIRIZADA` (e ausência de comando ao cancelar `PENDENTE_APROVACAO`), (2) ignorar `CertificateCollected` após `CANCELADO`, (3) rigor metrológico `APROVADO` vs `REPROVADO` + `reagendarCorretiva` (`US3`), e (4) sincronização dinâmica de `DIAS_ANTECEDENCIA_AVISO` por filial vs global (`US4`) + emissão de `CalibrationDueDetected` (`US6`)

### Implementation for User Story 2

- [ ] T009 [US2] Atualizar `AgendamentoService.cancelar` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/AgendamentoService.java` para gravar `OutboxEvent` e publicar `CancelExternalCalibrationCommand` em `scheduling.calibration.commands` quando o status anterior for `SOLICITACAO_ENVIADA` ou `AGENDADO_TERCEIRIZADA`
- [ ] T010 [US2] Implementar `MetrikaApiClient.cancelCalibration(String externalCalibrationId)` (`DELETE /api/v1/calibracoes/{id}`, tratando `204` e `404` como sucesso idempotente), `CalibrationBookingService.handleCancelCommand(...)` (transicionando para `StatusIntegracao.CANCELADA`, gravando `LogIntegracao(BOOKING_CANCELLED)` e publicando `BookingCancelled` via Outbox) e roteamento de `CancelExternalCalibrationCommand` em `integration-service/src/main/java/com/fabrica/integration/messaging/SchedulingCommandsConsumer.java`

---

## Phase 4: User Story 3 - Rigor Metrológico na Validação de Certificados (`APROVADO` vs `REPROVADO`) (Priority: P1) 🎯 MVP

**Goal**: Garantir que `dataProximaCalibracao`, `dataUltimaCalibracao` e `ultimoNumeroCertificado` avancem somente após validação `APROVADO`, preservando alerta no painel em `REPROVADO`, ignorando `CertificateCollected` em agendamentos `CANCELADO` e permitindo `reagendarCorretiva = true` na reprovação.

**Independent Test**: Executar `Spec007SchedulingFlowTest` e `SchedulingKafkaSagaIntegrationTest` (atualizado) validando que `dataProximaCalibracao` não avança na coleta, avança em `APROVADO`, permanece inalterada em `REPROVADO` e cria novo agendamento `PENDENTE_APROVACAO` quando `reagendarCorretiva = true`.

### Implementation for User Story 3

- [ ] T011 [US3] Atualizar `SagaOrchestratorService.handleCertificateCollected` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/SagaOrchestratorService.java` para: (1) ignorar `CertificateCollected` quando `ag.getStatus() == StatusAgendamento.CANCELADO`, e (2) **não** alterar `dataUltimaCalibracao`, `dataProximaCalibracao` nem `ultimoNumeroCertificado` antes da validação técnica
- [ ] T012 [US3] Adicionar `Boolean reagendarCorretiva` em `scheduling-service/src/main/java/com/fabrica/scheduling/dto/ValidarCertificadoRequest.java`, atualizar `CertificadoService.validar` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/CertificadoService.java` para avançar o cronograma do snapshot somente em `APROVADO` e criar agendamento corretivo `PENDENTE_APROVACAO` quando `REPROVADO` + `reagendarCorretiva == true`, e alinhar a asserção temporal em `scheduling-service/src/test/java/com/fabrica/scheduling/messaging/SchedulingKafkaSagaIntegrationTest.java`

---

## Phase 5: User Story 4 - Sincronização Dinâmica do Parâmetro `DIAS_ANTECEDENCIA_AVISO` (Priority: P1)

**Goal**: Publicar `ParameterUpdated` em `equipment.parameter.events` no `equipment-service` (validando valor `> 0`), replicar em `scheduling_db.parametro_snapshots` (Flyway `V2`) e aplicar resolução dinâmica por precedência filial → global → fallback (`30`) em `PainelVencimentoService` e `VencimentoMonitorService` sem `N+1`.

**Independent Test**: Alterar `DIAS_ANTECEDENCIA_AVISO` via `PUT /api/v1/parametros/DIAS_ANTECEDENCIA_AVISO` verificando evento `ParameterUpdated` e rejeição `422` para valor inválido (`<= 0`), e validar em `Spec007SchedulingFlowTest` o reflexo por filial no painel e no monitor.

### Tests for User Story 4 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T013 [P] [US4] Escrever `Spec007EquipmentImportAndParameterTest` em `equipment-service/src/test/java/com/fabrica/equipment/spec007/Spec007EquipmentImportAndParameterTest.java` testando: (1) validação `422` para `DIAS_ANTECEDENCIA_AVISO <= 0` ou não numérico, (2) publicação de `ParameterUpdated` em `equipment.parameter.events` (`@EmbeddedKafka`), e (3) importação `.xlsx` (layout `AN-NR-MAN-1001`) e `.csv` com upsert idempotente, criação automática de departamentos/terceirizadas e relatório linha a linha (`US7`)

### Implementation for User Story 4

- [ ] T014 [P] [US4] Adicionar `EquipmentTopic.PARAMETER_EVENTS` (`equipment.parameter.events`) e `EquipmentEventType.PARAMETER_UPDATED` em `equipment-service/src/main/java/com/fabrica/equipment/messaging/`, validar `DIAS_ANTECEDENCIA_AVISO` inteiro `> 0` e publicar `ParameterUpdated` pós-commit em `equipment-service/src/main/java/com/fabrica/equipment/service/ParametroService.java`
- [ ] T015 [US4] Criar migração `scheduling-service/src/main/resources/db/migration/V2__parametro_snapshots.sql`, entidade `ParametroSnapshot` (`id`, `chave`, `filialId`, `valor`, `updatedAt`), `ParametroSnapshotRepository`, `ParametroSnapshotResolver`, listener `@KafkaListener(topics = "equipment.parameter.events")` em `CqrsSnapshotConsumer` + `SnapshotSyncService.handleParameterEvent(...)` (com guarda `updatedAt`), e integrar `ParametroSnapshotResolver` em `PainelVencimentoService` e `VencimentoMonitorService` (incluindo emissão de `CalibrationDueDetected` via Outbox em `VencimentoMonitorService`)

---

## Phase 6: User Story 5 - Novo Módulo `api-gateway` (Porta `8080`, Spring Cloud Gateway) (Priority: P1)

**Goal**: Criar o API Gateway reativo (`api-gateway`, porta `8080`) com roteamento declarativo para todos os 5 microserviços, pré-validação JWT na borda (`401` RFC 7807), CORS centralizado, rate limiting em memória (`429` RFC 7807), fallback downstream (`503` RFC 7807), `X-Correlation-Id`, observabilidade OTel, `application-prod.yml` *fail-fast* e `Dockerfile` multi-stage non-root.

**Independent Test**: Executar `ApiGatewayRoutingAndSecurityTest` contra servidor downstream HTTP embarcado validando roteamento, rotas públicas, `401` RFC 7807 na borda, `429` rate limit, `503` fallback downstream, CORS preflight e `X-Correlation-Id`.

### Tests for User Story 5 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T016 [P] [US5] Escrever `ApiGatewayRoutingAndSecurityTest` em `api-gateway/src/test/java/com/fabrica/gateway/ApiGatewayRoutingAndSecurityTest.java` usando `WebTestClient` + servidor HTTP downstream embarcado (`HttpServer` JDK 21) validando: (1) `GET /api/v1/health` (`200`), (2) rota pública `/api/v1/auth/login` encaminhada sem JWT, (3) rota protegida sem/com JWT inválido bloqueada na borda com `401 application/problem+json`, (4) rota protegida com JWT válido encaminhada com `X-Correlation-Id` propagado, (5) rate limit excedido retornando `429 application/problem+json`, (6) downstream offline retornando `503 application/problem+json`, (7) CORS preflight `OPTIONS`, e (8) validação de `application-prod.yml` e `Dockerfile` non-root

### Implementation for User Story 5

- [ ] T017 [US5] Implementar `ApiGatewayApplication` (`Hooks.enableAutomaticContextPropagation()`), `HealthController`, `CorrelationIdFilter`, `JwtEdgeAuthFilter` (reutilizando `JwtTokenValidator` de `fabrica-platform-common`), `InMemoryRateLimitFilter` e `GatewayErrorWebExceptionHandler` (RFC 7807 `401`/`429`/`503`/`504`) em `api-gateway/src/main/java/com/fabrica/gateway/`
- [ ] T018 [P] [US5] Criar `api-gateway/src/main/resources/application.yml` (rotas declarativas para os 5 serviços, CORS global, rate limit e OTel `service.name=api-gateway`), `application-prod.yml` (*fail-fast* sem fallback de `JWT_SECRET`), `logback-spring.xml` (`ERROR`-only + `SensitiveDataMaskingConverter`), `api-gateway/src/test/resources/application.yml` e `api-gateway/Dockerfile` (multi-stage JRE 21 alpine non-root + `HEALTHCHECK`)

---

## Phase 7: User Story 6 - Novo Microserviço `notification-service` (E-mail SMTP + Webhook HTTP) (Priority: P1)

**Goal**: Criar o 5º microserviço `notification-service` (porta `8085`, `notification_db` com Flyway `V1__init.sql`), consumindo `iam.technician.events`, `scheduling.calibration.events` (`CalibrationDueDetected`, `CalibrationConcluded`, `BookingCancelled`) e `integration.calibration.events` (`BookingFailed`, `CertificateCollected`), despachando via SMTP e Webhook HTTP com idempotência, DLT, métrica `fabrica.notifications.sent`, API REST `/api/v1/notificacoes` + `/api/v1/canais-notificacao`, `application-prod.yml` *fail-fast* e `Dockerfile` non-root.

**Independent Test**: Executar testes TDD em `notification-service` com `@EmbeddedKafka`, stub/mock `JavaMailSender` e servidor Webhook HTTP real embarcado (`HttpServer` JDK 21) validando entrega SMTP + Webhook, idempotência, mascaramento de segredos, isolamento multi-filial, RBAC `ADMINISTRADOR`, reenvio manual e DLT.

### Tests for User Story 6 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T019 [P] [US6] Escrever `NotificationServiceEndToEndTest` e `NotificationControllerTest` em `notification-service/src/test/java/com/fabrica/notification/` cobrindo: (1) sincronização de `destinatario_snapshots` via `iam.technician.events`, (2) disparo SMTP + Webhook HTTP real em `CertificateCollected`, `BookingFailed`, `CalibrationDueDetected` e `CalibrationConcluded`, (3) idempotência para `eventId` duplicado e `.DLT` para poison pill, (4) registro de falha sanitizado sem vazamento de segredos e reenvio manual (`POST /api/v1/notificacoes/{id}/reenviar`), (5) CRUD multi-filial de `/api/v1/canais-notificacao` (`ADMINISTRADOR`, `403` para `INSTRUMENTADOR`, segredo mascarado), (6) listagem paginada `{data, meta}` em `/api/v1/notificacoes`, e (7) validação estrutural de `V1__init.sql`, `application-prod.yml` e `Dockerfile`

### Implementation for User Story 6

- [ ] T020 [P] [US6] Criar migração `notification-service/src/main/resources/db/migration/V1__init.sql` (`destinatario_snapshots`, `canais_notificacao`, `notificacoes`, `eventos_processados`), entidades JPA (`DestinatarioSnapshot` [`id`, `nome`, `email`, `role`, `filialId`, `ativo`, `updatedAt`], `CanalNotificacao` [`id`, `filialId`, `tipo`, `nome`, `destino`, `segredoHeader`, `eventosHabilitados`, `ativo`, `createdAt`, `updatedAt`], `Notificacao` [`id`, `filialId`, `eventoOrigemId`, `tipoEvento`, `canal`, `destinatario`, `assunto`, `corpoResumo`, `status`, `tentativas`, `ultimoErro`, `enviadoEm`, `createdAt`], `EventoProcessado` [`eventId`, `eventType`, `processedAt`], enums `CanalTipo`, `StatusNotificacao`, `TipoCanalConfig`) e repositórios em `notification-service/src/main/java/com/fabrica/notification/`
- [ ] T021 [P] [US6] Implementar configuração de infraestrutura do `notification-service`: `NotificationApplication`, `SecurityConfig` (JWT stateless via `fabrica-platform-common`, CORS, RBAC `ADMINISTRADOR` em `/canais-notificacao/**` e `/notificacoes/*/reenviar`), `KafkaConfig` (`DefaultErrorHandler` + `DeadLetterPublishingRecoverer` `.DLT`), `OtelLogbackConfig`, `GlobalExceptionHandler` (RFC 7807 incluindo `500`), `application.yml`, `application-prod.yml` (*fail-fast* exigindo `DB_PASSWORD`, `JWT_SECRET`, `MAIL_HOST`, `MAIL_USERNAME`, `MAIL_PASSWORD`), `logback-spring.xml`, `src/test/resources/application.yml` e `notification-service/Dockerfile`
- [ ] T022 [US6] Implementar remetentes `EmailNotificationSender` (`JavaMailSender`) e `WebhookNotificationSender` (`RestClient` + header opcional `X-Webhook-Secret` + sanitização de erros), serviços `DestinatarioSyncService`, `CanalNotificacaoService` e `NotificationDispatchService` (com métrica `fabrica.notifications.sent`), consumidor Kafka `NotificationEventConsumer` (`iam.technician.events`, `scheduling.calibration.events`, `integration.calibration.events`), DTOs e controllers (`NotificacaoController`, `CanalNotificacaoController`, `HealthController`) em `notification-service/src/main/java/com/fabrica/notification/`

---

## Phase 8: User Story 7 - Importação da Planilha `AN-NR-MAN-1001` e Stack Completa Docker Compose (Priority: P2)

**Goal**: Implementar importação em lote `.xlsx`/`.csv` em `POST /api/v1/instrumentos/importacao` no `equipment-service` (com criação automática de departamentos/terceirizadas, upsert por TAG e propagação de cronograma inicial para o `scheduling-service`) e criar `docker-compose.stack.yml` + `infra/metrika/Dockerfile` + atualização de `.github/workflows/ci.yml`.

**Independent Test**: Executar `Spec007EquipmentImportAndParameterTest` validando importação `.xlsx` e `.csv`, validar preenchimento de cronograma inicial no `SnapshotSyncService` e validar `docker compose -f docker-compose.stack.yml config -q`.

### Implementation for User Story 7

- [ ] T023 [US7] Implementar `InstrumentoImportService` (leitura `.xlsx` com Apache POI para abas `SEMESTRAL`/`ANUAL` e `.csv` UTF-8, criação idempotente de `Departamento` e `EmpresaTerceirizada` ausentes, upsert por `(filialId, tag)`, relatório `{totalLidas, criados, atualizados, ignorados, erros[]}` e propagação de campos opcionais `dataUltimaCalibracao`/`dataProximaCalibracao`/`ultimoNumeroCertificado` no evento `InstrumentCreated`/`InstrumentUpdated`), DTO `InstrumentoImportResponse` e endpoint `POST /api/v1/instrumentos/importacao` (restrito a `ADMINISTRADOR`) em `equipment-service/src/main/java/com/fabrica/equipment/`
- [ ] T024 [P] [US7] Atualizar `SnapshotSyncService.handleInstrumentEvent` em `scheduling-service/src/main/java/com/fabrica/scheduling/service/SnapshotSyncService.java` para preencher `dataUltimaCalibracao`, `dataProximaCalibracao` e `ultimoNumeroCertificado` vindos de eventos de importação quando o snapshot ainda não possuir cronograma preenchido
- [ ] T025 [P] [US7] Criar `infra/metrika/Dockerfile` (Python 3.11-slim + FastAPI/Uvicorn para `system-api-mock/backend`), `docker-compose.stack.yml` (PostgreSQL 5 bancos, Kafka KRaft, Mailpit `1025`/`8025`, `metrika-mock`, `iam-service`, `equipment-service`, `scheduling-service`, `integration-service`, `notification-service` e `api-gateway:8080` em `fabrica-net`) e atualizar os 4 `Dockerfile` existentes para copiar também `api-gateway/pom.xml` e `notification-service/pom.xml` no estágio `builder` do reactor Maven
- [ ] T026 [P] [US7] Atualizar `.github/workflows/ci.yml` adicionando validação `docker compose -f docker-compose.stack.yml config -q` ao job de validação de Composes

---

## Phase 9: Polish & Verification

**Purpose**: Execução completa do monorepo nos 7 módulos (`mvn test -B`), validação dos 4 Docker Composes e atualização final da documentação empírica no TCC.

- [ ] T027 Executar `mvn test -B` em todo o monorepo (`fabrica-platform-common`, `iam-service`, `equipment-service`, `scheduling-service`, `integration-service`, `notification-service`, `api-gateway`) e validar `docker compose config -q` nos 4 arquivos Compose (`docker-compose.yml`, `docker-compose.stack.yml`, `docker-compose.observability.dev.yml`, `docker-compose.observability.prod.yml`)
- [ ] T028 Atualizar documentação empírica da implementação de `007-gateway-notificacoes-fechamento-fluxo` em `tcc1/Documentos auxiliares/` (`01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md`, `05-comparativo-antes-vs-sdd.md`)
