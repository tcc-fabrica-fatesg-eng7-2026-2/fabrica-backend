# Research & Technical Decisions: 005-observabilidade-otel-grafana

**Date**: 2026-11-30  
**Feature**: `specs/005-observabilidade-otel-grafana/spec.md`  
**Constitution**: `.specify/memory/constitution.md` (v1.0.0)

---

## 1. Arquitetura de Observabilidade: OpenTelemetry Collector + Grafana LGTM Stack

- **Decision**: Adotar **OpenTelemetry Collector (`otel/opentelemetry-collector-contrib:0.114.0`)** como ponto único de ingestão OTLP (`gRPC :4317` e `HTTP :4318`) recebendo os três sinais dos 4 microserviços e roteando para a stack Grafana open-source:
  - **Traces** → **Grafana Tempo (`grafana/tempo:2.6.1`)** via `otlp` gRPC (`tempo:4317`).
  - **Metrics** → **Prometheus (`prom/prometheus:v2.55.1`)** habilitado com `--web.enable-otlp-receiver` e `--enable-feature=exemplar-storage`, recebendo via `otlphttp/prometheus` (`http://prometheus:9090/api/v1/otlp`).
  - **Logs (`ERROR` e `CRITICAL`/`FATAL`)** → **Grafana Loki (`grafana/loki:3.2.1`)** com ingestão OTLP nativa (`/otlp`) e `structured_metadata` habilitado, recebendo via `otlphttp/loki` (`http://loki:3100/otlp`).
  - **Visualização & Correlação** → **Grafana (`grafana/grafana:11.3.0`)** provisionado como código com datasources interligados (`Prometheus ↔ Tempo ↔ Loki`: *Trace to Logs*, *Trace to Metrics*, *Logs to Traces* por `trace_id` e *Exemplars*).
- **Rationale**:
  - Os 4 microserviços conhecem **apenas o padrão aberto OTLP**, nunca a API proprietária de Tempo, Loki ou Prometheus.
  - Usar ingestão OTLP nativa no Prometheus `v2.55+` e no Loki `3.2+` elimina o antigo exporter `loki` (depreciado no OTel Collector) e dispensa expor portas `/actuator/prometheus` nos microserviços (reduzindo superfície de ataque em produção).
- **Alternatives considered**:
  - *Promtail / Alloy coletando arquivos `.log` em disco*: rejeitada na v1 porque exige volumes compartilhados de log entre host/containers e acoplamento a parsers regex; o envio OTLP direto via OpenTelemetry Logback Appender preserva `trace_id`, `span_id`, severidade numérica e atributos estruturados nativamente.

---

## 2. Instrumentação dos 4 Microserviços (Java 21 + Spring Boot `3.2.0`)

- **Decision**: Instrumentar `iam-service`, `equipment-service`, `scheduling-service` e `integration-service` usando o ecossistema nativo Spring Boot `3.2.0` + Micrometer Observation + OpenTelemetry SDK (via gestão de versões no `pom.xml` pai, sem biblioteca Java compartilhada de domínio para preservar o Princípio II):
  - `org.springframework.boot:spring-boot-starter-actuator` (expondo apenas `health` internamente; `/api/v1/health` continua como contrato público).
  - `io.micrometer:micrometer-tracing-bridge-otel` (ponte Micrometer Observation → OpenTelemetry Tracer, populando automaticamente `traceId` e `spanId` no MDC).
  - `io.opentelemetry:opentelemetry-exporter-otlp` (exportação assíncrona, em lote e *fail-open* de traces para `OTEL_EXPORTER_OTLP_ENDPOINT`).
  - `io.micrometer:micrometer-registry-otlp` (exportação OTLP HTTP de métricas RED, JVM, HikariCP, Kafka e métricas customizadas `fabrica.*`).
  - `io.opentelemetry.instrumentation:opentelemetry-logback-appender-1.0` (alinhado ao `opentelemetry-sdk` do Spring Boot `3.2.0`) integrado ao `logback-spring.xml` de cada serviço para envio OTLP de logs.
- **Descobertas técnicas críticas identificadas antes do código (evidência SDD)**:
  1. **Propagação Kafka em `KafkaConfig` customizados**: os 4 serviços definem beans explícitos `KafkaTemplate` (`iamKafkaTemplate`, `equipmentKafkaTemplate`, `sagaKafkaTemplate`, `integrationKafkaTemplate`). Em Spring Kafka `3.1` (Spring Boot `3.2.0`), propriedades `spring.kafka.template.observation-enabled=true` só afetam o `KafkaTemplate` autoconfigurado; beans manuais precisam chamar explicitamente `template.setObservationEnabled(true)` (e `ConcurrentKafkaListenerContainerFactory` / `spring.kafka.listener.observation-enabled=true` no lado consumidor) para injetar/extrair o header W3C `traceparent` nas mensagens Kafka!
  2. **Propagação HTTP no `MetrikaApiClient`**: atualmente `MetrikaApiClient` instancia `RestClient.builder()` diretamente (sem injetar `RestClient.Builder` autoconfigurado pelo Spring Boot). Migrar para `RestClient.Builder` injetado garante spans HTTP de saída automáticos e propagação de `traceparent` para o Metrika.
  3. **Segurança no `SecurityConfig`**: como métricas são enviadas via push OTLP (`micrometer-registry-otlp`), não há necessidade de abrir `/actuator/**` publicamente; apenas `/api/v1/health` permanece público.

---

## 3. Política de Logs Inicialmente Somente `ERROR` e `CRITICAL` + Sanitização Dupla

- **Decision**: Implementar **defesa em profundidade em duas camadas** para garantir que apenas logs `ERROR` e `CRITICAL`/`FATAL` sejam armazenados no Loki na v1, com zero vazamento de segredos:
  1. **Camada 1 — Origem (`logback-spring.xml` por serviço)**:
     - Appender `CONSOLE`: mantém saída local formatada com `[service,traceId,spanId]` para depuração de desenvolvimento.
     - Appender `OTEL_CRITICAL`: aplica `ch.qos.logback.classic.filter.ThresholdFilter` com `<level>${OTEL_LOG_LEVEL_THRESHOLD:-ERROR}</level>` (descartando `TRACE`, `DEBUG`, `INFO`, `WARN` antes mesmo de serializar/enviar pela rede).
     - Conversor/filtro de mascaramento sanitizando `Bearer <token>`, `password`, `secret` e `refreshToken`.
  2. **Camada 2 — OpenTelemetry Collector (`filter/logs_error_only` + `transform/redact_secrets`)**:
     - `filter/logs_error_only`: descarta explicitamente qualquer log record com `severity_number < SEVERITY_NUMBER_ERROR` (`< 17`), mantendo apenas `ERROR` (`17`–`20`) e `FATAL`/`CRITICAL` (`21`–`24`).
     - `transform/redact_secrets`: aplica `replace_pattern` em `body` e atributos de logs/spans removendo tokens `Bearer`, `password`, `secret` e `authorization`.
- **Rationale**:
  - Contém volume de armazenamento e ruído operacional na entrada em produção, mantendo evolução trivial no futuro (basta ajustar `OTEL_LOG_LEVEL_THRESHOLD` e o filtro do Collector se o time decidir coletar `WARN` ou `INFO` posteriormente).
  - No Loki `3.x`, apenas `service_name`, `deployment_environment` e `severity_text` viram labels indexados; `trace_id`, `span_id`, `logger` e identificadores de negócio vão como *structured metadata* (evitando explosão de cardinalidade).

---

## 4. Segregação de Ambientes: Compose de Desenvolvimento vs. Compose de Produção

- **Decision**: Criar dois arquivos Docker Compose independentes e dedicados na raiz de `fabrica-backend/`, preservando `docker-compose.yml` (PostgreSQL + Kafka) intacto e interoperável via rede compartilhada `fabrica-net`:
  - **`docker-compose.observability.dev.yml`** (configurações em `infra/observability/dev/`):
    - **Sampling**: `100%` (`always_on`) para depuração completa de cada chamada.
    - **Portas em `127.0.0.1`**: Grafana `:3000`, OTel Collector `:4317` (gRPC) / `:4318` (HTTP) / `:55679` (zPages), Prometheus `:9090`, Tempo `:3200`, Loki `:3100`.
    - **Autenticação Grafana**: login simplificado para dev local (`admin`/`admin` com override por env).
    - **Retenção**: curta (`24h` Tempo, `48h` Loki, `3d` Prometheus) para baixo uso de disco local.
    - **Suporte híbrido**: funciona tanto com os 4 microserviços rodando no host (`mvn spring-boot:run` enviando para `http://localhost:4318`) quanto containerizados na rede `fabrica-net`.
  - **`docker-compose.observability.prod.yml`** (configurações em `infra/observability/prod/` + template `.env.observability.prod.example`):
    - **Isolamento de rede**: rede `observability-internal` (`internal: true`) para Prometheus, Tempo e Loki (nenhuma porta de backend publicada no host); apenas Grafana (porta configurável `${GRAFANA_BIND_ADDRESS:-127.0.0.1}:${GRAFANA_PORT:-3000}:3000`) e o endpoint de ingestão OTLP do Collector na rede privada da aplicação (`fabrica-net`).
    - **Credenciais obrigatórias**: `${GRAFANA_ADMIN_USER:?}` e `${GRAFANA_ADMIN_PASSWORD:?}` (o Compose recusa subir se ausentes), `GF_AUTH_ANONYMOUS_ENABLED=false`, `GF_USERS_ALLOW_SIGN_UP=false`.
    - **Amostragem inteligente (*Tail-Based Sampling* no Collector)**: mantém **100% dos traces com `status_code == ERROR`**, **100% dos traces com latência `>= 1000ms`** e **15% probabilístico** dos traces saudáveis rápidos.
    - **Proteção e estabilidade**: `memory_limiter` + `batch` + `sending_queue` no OTel Collector; `deploy.resources.limits` (CPU e RAM) em todos os containers; `restart: unless-stopped`; `healthcheck` em todos os 5 containers.
    - **Retenção estendida**: `15d` Prometheus, `7d`–`14d` Tempo, `30d` Loki (viável justamente porque logs estão restritos a `ERROR`/`CRITICAL`).
- **Rationale**:
  - Separa de forma limpa ergonomia de desenvolvimento e hardening de produção, atendendo integralmente ao requisito explícito do projeto e às boas práticas de engenharia de confiabilidade (SRE).

---

## 5. Isolamento nos Testes Automatizados (`mvn test`)

- **Decision**:
  - Em `src/test/resources/application.yml` de todos os 4 serviços: `management.tracing.enabled=false` e `management.otlp.metrics.export.enabled=false` (e appender OTLP desativado no perfil de teste), impedindo chamadas de rede ou atrasos durante `mvn test`.
  - Testes automatizados específicos de observabilidade validarão: (1) presença de `traceId`/`spanId` e propagação em observação de teste (via `TestObservationRegistry` / `InMemorySpanExporter` ou filtro Logback), (2) incremento real das métricas customizadas `fabrica.*` via `MeterRegistry`, (3) filtro Logback descartando `INFO`/`WARN` e aceitando `ERROR`, (4) mascaramento de segredos no conversor de logs, e (5) validação sintática/estrutural de `docker-compose.observability.dev.yml` e `docker-compose.observability.prod.yml`.
