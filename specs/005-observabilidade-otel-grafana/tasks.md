# Tasks: Observabilidade Distribuída (Traces, Métricas e Logs Críticos) com OpenTelemetry e Grafana

**Input**: Design documents from `/specs/005-observabilidade-otel-grafana/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/observability-contracts.yaml`, `quickstart.md`

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated verification tests written and confirmed failing before implementation.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`, `[US2]`, `[US3]`, `[US4]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup (Parent POM & OTel Dependencies Across 4 Microservices)

**Purpose**: Gerenciar versões OpenTelemetry/Micrometer no `pom.xml` pai, adicionar dependências de observabilidade nos 4 microserviços sem acoplamento de domínio e garantir desativação da exportação externa nos perfis `src/test`.

- [X] T001 Adicionar propriedades e gestão de versões (`opentelemetry-logback-appender-1.0` compatível com `opentelemetry-sdk` do Spring Boot `3.2.0`) no POM agregador raiz em `pom.xml`
- [X] T002 [P] Adicionar dependências `spring-boot-starter-actuator`, `micrometer-tracing-bridge-otel`, `opentelemetry-exporter-otlp`, `micrometer-registry-otlp` e `opentelemetry-logback-appender-1.0` em `iam-service/pom.xml`, `equipment-service/pom.xml`, `scheduling-service/pom.xml` e `integration-service/pom.xml`
- [X] T003 [P] Atualizar `docker-compose.yml` adicionando rede compartilhada `fabrica-net` para interoperabilidade com as stacks de observabilidade `dev` e `prod` (sem alterar portas existentes `5432`/`9092`) em `docker-compose.yml`

---

## Phase 2: User Story 1 - Rastreamento Distribuído Ponta a Ponta (Priority: P1) 🎯 MVP

**Goal**: Habilitar tracing OpenTelemetry OTLP com Resource Attributes canônicos (`service.name`, `service.namespace=fabrica-backend`, `service.version`, `deployment.environment`) nos 4 microserviços, ativar `KafkaTemplate.setObservationEnabled(true)` e `spring.kafka.listener.observation-enabled=true` para propagação W3C `traceparent` no Kafka, e migrar `MetrikaApiClient` para `RestClient.Builder` injetado.

**Independent Test**: Executar `ObservabilityTracingConfigTest` confirmando `KafkaTemplate` com observação ativa, `RestClient.Builder` injetado em `MetrikaApiClient`, propriedades OTLP/resource attributes configuradas e desabilitação de exportação externa no perfil de teste.

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [X] T004 [P] [US1] Escrever `ObservabilityTracingConfigTest` validando que `KafkaTemplate` está com `observationEnabled=true`, `MetrikaApiClient` recebe `RestClient.Builder` instrumentado do Spring e o contexto de testes desativa exportação OTLP externa em `integration-service/src/test/java/com/fabrica/integration/observability/ObservabilityTracingConfigTest.java` e `scheduling-service/src/test/java/com/fabrica/scheduling/observability/ObservabilityTracingConfigTest.java`

### Implementation for User Story 1

- [X] T005 [P] [US1] Configurar `management.tracing`, `management.otlp.tracing`, `management.otlp.metrics`, `management.metrics.tags` / resource attributes (`service.name`, `service.namespace`, `service.version`, `deployment.environment`), `spring.kafka.listener.observation-enabled=true` e exposição mínima segura do Actuator (`health` apenas) nos 4 `src/main/resources/application.yml` e desabilitação de exportação externa nos 4 `src/test/resources/application.yml` (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`)
- [X] T006 [P] [US1] Habilitar `template.setObservationEnabled(true)` nos beans `KafkaTemplate` customizados em `iam-service/src/main/java/com/fabrica/iam/config/KafkaProducerConfig.java`, `equipment-service/src/main/java/com/fabrica/equipment/config/KafkaProducerConfig.java`, `scheduling-service/src/main/java/com/fabrica/scheduling/config/KafkaConfig.java` e `integration-service/src/main/java/com/fabrica/integration/config/KafkaConfig.java`
- [X] T007 [US1] Refatorar `MetrikaApiClient` para receber `RestClient.Builder` injetado pelo Spring Boot (com construtor conveniente para testes unitários diretos) garantindo spans HTTP de saída e propagação W3C `traceparent` nas chamadas ao Metrika em `integration-service/src/main/java/com/fabrica/integration/client/MetrikaApiClient.java`

---

## Phase 3: User Story 2 - Métricas Operacionais e Customizadas de Domínio (Priority: P1) 🎯 MVP

**Goal**: Instrumentar as 7 métricas customizadas de domínio especificadas em `data-model.md` (`fabrica.calibration.monitor.runs`, `fabrica.calibration.bookings.dispatched`, `fabrica.calibration.certificates.validated`, `fabrica.integration.bookings`, `fabrica.integration.dlq.messages`, `fabrica.integration.polling.cycles`, `fabrica.integration.certificates.collected`) com tags de baixa cardinalidade, somadas às métricas padrão RED/JVM/HikariCP/Kafka exportadas via OTLP.

**Independent Test**: Executar `DomainMetricsTest` em `scheduling-service` e `integration-service` validando via `MeterRegistry` o registro e incremento das 7 métricas customizadas com as tags exatas especificadas em `data-model.md` (sem tags de alta cardinalidade).

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [X] T008 [P] [US2] Escrever `DomainMetricsTest` em `scheduling-service` validando incremento de `fabrica.calibration.monitor.runs`, `fabrica.calibration.bookings.dispatched` e `fabrica.calibration.certificates.validated` no `MeterRegistry` em `scheduling-service/src/test/java/com/fabrica/scheduling/observability/DomainMetricsTest.java`
- [X] T009 [P] [US2] Escrever `DomainMetricsTest` em `integration-service` validando incremento de `fabrica.integration.bookings`, `fabrica.integration.dlq.messages`, `fabrica.integration.polling.cycles` e `fabrica.integration.certificates.collected` no `MeterRegistry` em `integration-service/src/test/java/com/fabrica/integration/observability/DomainMetricsTest.java`

### Implementation for User Story 2

- [X] T010 [P] [US2] Instrumentar `MeterRegistry` em `VencimentoMonitorService`, `AgendamentoService` e `CertificadoService` emitindo `fabrica.calibration.monitor.runs` (`outcome`), `fabrica.calibration.bookings.dispatched` (`origin`, `status`) e `fabrica.calibration.certificates.validated` (`decision`) em `scheduling-service/src/main/java/com/fabrica/scheduling/service/`
- [X] T011 [P] [US2] Instrumentar `MeterRegistry` em `CalibrationBookingService` e `CertificatePollingService` emitindo `fabrica.integration.bookings` (`outcome`), `fabrica.integration.dlq.messages` (`reason`), `fabrica.integration.polling.cycles` (`outcome`) e `fabrica.integration.certificates.collected` (`outcome`) em `integration-service/src/main/java/com/fabrica/integration/service/`

---

## Phase 4: User Story 3 - Logs Seletivos Somente `ERROR` e `CRITICAL` com Correlação e Sanitização (Priority: P1) 🎯 MVP

**Goal**: Configurar `logback-spring.xml` nos 4 microserviços com correlação `traceId`/`spanId` no MDC, appender OTLP protegido por `ThresholdFilter(${OTEL_LOG_LEVEL_THRESHOLD:-ERROR})` (descartando `TRACE`/`DEBUG`/`INFO`/`WARN`), ponte OpenTelemetry SDK para logs (`OtelLogbackConfig`) e sanitização de segredos (`Bearer`, `password`, `secret`, `token`, `jwt`) em logs de erro.

**Independent Test**: Executar `CriticalLogPolicyTest` validando que o filtro Logback aceita apenas `ERROR` (rejeita `DEBUG`, `INFO`, `WARN`), que o sanitizador mascara tokens Bearer/senhas/segredos e que falhas definitivas de integração/consumo Kafka emitem logs em nível `ERROR` com dados sanitizados.

### Tests for User Story 3 (TDD — Write FIRST and confirm FAIL) ⚠️

- [X] T012 [P] [US3] Escrever `CriticalLogPolicyTest` validando: (1) `logback-spring.xml` presente nos 4 microserviços com `ThresholdFilter` padrão `ERROR` configurável por `OTEL_LOG_LEVEL_THRESHOLD`, (2) eventos `DEBUG`/`INFO`/`WARN` bloqueados e `ERROR` aceitos pelo filtro do appender OTLP, (3) mascaramento de `Bearer <token>`, `password=...`, `secret=...` e `access_token=...` sem vazamento (FR-005, FR-007, SC-003) em `integration-service/src/test/java/com/fabrica/integration/observability/CriticalLogPolicyTest.java`

### Implementation for User Story 3

- [X] T013 [P] [US3] Criar `SensitiveDataMaskingConverter` (mascaramento regex de `Bearer`, `password`, `senha`, `secret`, `access_token`, `refresh_token`, `jwt`) e `OtelLogbackConfig` (instalando `OpenTelemetryAppender` sobre `OpenTelemetrySdk` com `OtlpHttpLogRecordExporter` *fail-open* quando `management.otlp.logging.enabled=true`) nos 4 microserviços (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`)
- [X] T014 [P] [US3] Criar `logback-spring.xml` nos 4 microserviços com `CONSOLE` exibindo `[%X{traceId:-},%X{spanId:-}]` sanitizado e `OTEL_CRITICAL` com `ThresholdFilter(${OTEL_LOG_LEVEL_THRESHOLD:-ERROR})` ativo fora do perfil `test` em `{iam,equipment,scheduling,integration}-service/src/main/resources/logback-spring.xml`
- [X] T015 [US3] Garantir registro em nível `log.error(...)` sanitizado para falhas definitivas de booking/DLQ, falhas de polling e exceções não tratadas de consumo Kafka em `integration-service` (`CalibrationBookingService`, `CertificatePollingService`, `SchedulingCommandsConsumer`) e `scheduling-service` (`CqrsSnapshotConsumer`, `IntegrationEventConsumer`)

---

## Phase 5: User Story 4 - Composes Separados (`dev` vs. `prod`), OTel Collector e Grafana Provisionado (Priority: P1) 🎯 MVP

**Goal**: Entregar a infraestrutura completa de observabilidade como código: `docker-compose.observability.dev.yml` (`infra/observability/dev/`), `docker-compose.observability.prod.yml` (`infra/observability/prod/` + `.env.observability.prod.example`), e provisionamento automático do Grafana (`infra/observability/grafana/provisioning/` com 3 datasources correlacionados + 2 dashboards JSON).

**Independent Test**: Validar sintaxe e regras de segurança de ambos os composes (`dev` passa sem env extra; `prod` falha sem `GRAFANA_ADMIN_USER`/`GRAFANA_ADMIN_PASSWORD` e passa quando informados; `prod` possui rede `observability-internal` com `internal: true`, `limits` em todos os serviços, `tail_sampling` + `filter/logs_error_only` + `transform/redact_secrets` no Collector).

### Tests for User Story 4 (TDD — Write FIRST and confirm FAIL) ⚠️

- [X] T016 [P] [US4] Escrever `ObservabilityStackConfigTest` validando estruturalmente os YAMLs/JSONs de observabilidade: presença de `docker-compose.observability.dev.yml`, `docker-compose.observability.prod.yml` e `.env.observability.prod.example`; segregação de políticas `dev` (`100%` sampling) vs `prod` (`tail_sampling`, `memory_limiter`, `observability-internal`, `resources.limits`, `${GRAFANA_ADMIN_PASSWORD:?}`); filtro duplo `severity_number < SEVERITY_NUMBER_ERROR` e `transform/redact_secrets` em ambos os `otel-collector-config.yaml`; e validade dos 3 datasources + 2 dashboards JSON do Grafana em `integration-service/src/test/java/com/fabrica/integration/observability/ObservabilityStackConfigTest.java`

### Implementation for User Story 4

- [X] T017 [P] [US4] Criar configurações do ambiente **DEV** em `infra/observability/dev/`: `otel-collector-config.yaml` (OTLP `:4317`/`:4318`, zPages `:55679`, 100% traces → Tempo, metrics → Prometheus OTLP, logs com `filter/logs_error_only` + `transform/redact_secrets` → Loki `/otlp`), `tempo.yaml` (retenção `24h`), `prometheus.yml` e `loki-config.yaml` (retenção `48h`, `allow_structured_metadata: true`)
- [X] T018 [P] [US4] Criar configurações do ambiente **PROD** em `infra/observability/prod/`: `otel-collector-config.yaml` (`memory_limiter`, `tail_sampling` 100% erros + 100% latência >= 1s + 15% saudáveis, `filter/logs_error_only`, `transform/redact_secrets`, `batch` + `sending_queue`), `tempo.yaml` (retenção `168h`), `prometheus.yml` e `loki-config.yaml` (retenção `720h`, limites de taxa, `allow_structured_metadata: true`)
- [X] T019 [P] [US4] Criar provisionamento do Grafana como código em `infra/observability/grafana/provisioning/`: `datasources/datasources.yaml` (Prometheus com exemplars → Tempo; Tempo com `tracesToLogsV2` → Loki e `tracesToMetrics` → Prometheus; Loki com derived field `trace_id` → Tempo), `dashboards/dashboards.yaml`, `dashboards/fabrica-overview.json` e `dashboards/fabrica-saga-integration.json`
- [X] T020 [US4] Criar `docker-compose.observability.dev.yml`, `docker-compose.observability.prod.yml` e `.env.observability.prod.example` na raiz de `fabrica-backend/` conforme `contracts/observability-contracts.yaml` e `data-model.md`

---

## Phase 6: Polish & Verification

**Purpose**: Validação completa via `docker compose config -q` (`dev` e `prod`), execução do `mvn test -B` em todos os 4 microserviços do monorepo e atualização final da documentação empírica no TCC.

- [X] T021 Executar validação `docker compose -f docker-compose.yml config -q`, `docker compose -f docker-compose.observability.dev.yml config -q` e `docker compose -f docker-compose.observability.prod.yml config -q` (confirmando recusa sem credenciais e aprovação com credenciais)
- [X] T022 Executar `mvn test -B` completo nos 4 microserviços do monorepo (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) validando 100% de passagem dos 33 testes funcionais + novos testes de observabilidade sem skips
- [X] T023 Atualizar documentação empírica da implementação de `005-observabilidade-otel-grafana` em `tcc1/Documentos auxiliares/` (`01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md`, `05-comparativo-antes-vs-sdd.md` e status `Aceito` em `ADR-005`)

---

## Dependencies & Execution Order

- **Phase 1 (T001–T003)** → **Phase 2 (US1: T004–T007)** → **Phase 3 (US2: T008–T011)** → **Phase 4 (US3: T012–T015)** → **Phase 5 (US4: T016–T020)** → **Phase 6 (T021–T023)**.
- Em cada fase US1–US4, os testes (`T004`, `T008`, `T009`, `T012`, `T016`) são escritos e verificados em falha (RED) antes do código/infraestrutura correspondente (GREEN).
- `T017`–`T020` (infraestrutura Docker Compose `dev`/`prod` e Grafana) podem ser produzidos em paralelo após `T016`.
