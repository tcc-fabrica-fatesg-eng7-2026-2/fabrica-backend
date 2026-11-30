# Telemetry Data Model: 005-observabilidade-otel-grafana

**Feature**: `specs/005-observabilidade-otel-grafana/spec.md`  
**Scope**: Cross-cutting em todos os 4 microserviços (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) + Stack OpenTelemetry / Grafana

---

## 1. OpenTelemetry Resource Attributes (Canônicos)

Todo trace, métrica e log emitido pelos 4 microserviços DEVE carregar os seguintes atributos de recurso:

| Atributo | Origem | Exemplo | Obrigatório |
|---|---|---|---|
| `service.name` | `${spring.application.name}` | `scheduling-service` | Sim |
| `service.namespace` | Fixo / env | `fabrica-backend` | Sim |
| `service.version` | Versão do artefato Maven | `0.1.0-SNAPSHOT` | Sim |
| `deployment.environment` | `${DEPLOYMENT_ENVIRONMENT:dev}` | `dev` \| `prod` | Sim |

---

## 2. Modelo de Traces & Propagação

| Sinal / Salto | Instrumentação | Propagação | Atributos Principais |
|---|---|---|---|
| HTTP Server (REST `/api/v1/**`) | Spring Boot Web + Micrometer Observation | Extrai `traceparent` / `tracestate` (W3C) | `http.request.method`, `http.route`, `http.response.status_code`, `error.type` |
| HTTP Client (`MetrikaApiClient`) | Spring `RestClient.Builder` instrumentado | Injeta `traceparent` (W3C) | `http.request.method`, `server.address`, `http.response.status_code` |
| Kafka Producer (4 serviços) | `KafkaTemplate.setObservationEnabled(true)` | Injeta `traceparent` nos `RecordHeaders` | `messaging.system=kafka`, `messaging.destination.name`, `messaging.operation=publish` |
| Kafka Consumer (`scheduling`, `integration`) | `spring.kafka.listener.observation-enabled=true` | Extrai `traceparent` dos `RecordHeaders` | `messaging.system=kafka`, `messaging.destination.name`, `messaging.operation=process` |

---

## 3. Catálogo de Métricas (Padrão + Customizadas de Domínio)

### 3.1 Métricas Padrão (Micrometer → OTLP → Prometheus)
- `http_server_requests_seconds` (histograma / buckets para p50, p95, p99 + exemplars com `trace_id`)
- `jvm_memory_used_bytes`, `jvm_gc_pause_seconds`, `jvm_threads_live_threads`, `process_cpu_usage`
- `hikaricp_connections_active`, `hikaricp_connections_pending`, `hikaricp_connections_timeout_total`
- `spring_kafka_template_seconds`, `spring_kafka_listener_seconds`

### 3.2 Métricas Customizadas de Domínio (`fabrica.*`)

| Nome da Métrica | Tipo | Serviço Emissor | Tags Permitidas (Baixa Cardinalidade) | Descrição |
|---|---|---|---|---|
| `fabrica.calibration.monitor.runs` | Counter | `scheduling-service` | `outcome` (`success`\|`error`) | Execuções da rotina de monitoramento de vencimentos |
| `fabrica.calibration.bookings.dispatched` | Counter | `scheduling-service` | `origin` (`AUTOMATICO`\|`MANUAL`), `status` (`SOLICITACAO_ENVIADA`\|`PENDENTE_APROVACAO`) | Agendamentos criados ou enviados à Saga |
| `fabrica.calibration.certificates.validated` | Counter | `scheduling-service` | `decision` (`APROVADO`\|`REPROVADO`) | Certificados validados tecnicamente |
| `fabrica.integration.bookings` | Counter | `integration-service` | `outcome` (`succeeded`\|`failed`\|`duplicate`) | Resultado das aberturas de calibração na terceirizada (Metrika) |
| `fabrica.integration.dlq.messages` | Counter | `integration-service` | `reason` (`timeout`\|`http_5xx`\|`http_4xx`\|`unknown`) | Mensagens encaminhadas para `integration.calibration.dlq` |
| `fabrica.integration.polling.cycles` | Timer / Counter | `integration-service` | `outcome` (`success`\|`partial_error`) | Duração e contagem dos ciclos de polling de certificados |
| `fabrica.integration.certificates.collected` | Counter | `integration-service` | `outcome` (`collected`\|`pending`\|`error`) | Resultado por item avaliado no polling de certificados |

> **Regra de Cardinalidade:** `agendamentoId`, `instrumentoId`, `filialId` e `numeroCertificado` **NUNCA** entram como tags de métricas Prometheus (ficam em traces e logs).

---

## 4. Modelo de Logs Críticos (`ERROR` e `CRITICAL`/`FATAL`) no Loki

### 4.1 Política de Severidade (v1)
- **Aceitos no pipeline centralizado:** `ERROR` (`severity_number` `17`–`20`) e `FATAL`/`CRITICAL` (`severity_number` `21`–`24`).
- **Descartados no pipeline centralizado:** `TRACE` (`1`–`4`), `DEBUG` (`5`–`8`), `INFO` (`9`–`12`), `WARN` (`13`–`16`).
- **Configuração dinâmica:** variável `OTEL_LOG_LEVEL_THRESHOLD` (padrão `ERROR`) nos microserviços + filtro `filter/logs_error_only` no OTel Collector.

### 4.2 Labels Indexados vs. Structured Metadata (Loki 3.x)

| Campo | Classificação no Loki | Exemplo | Observação |
|---|---|---|---|
| `service_name` | Label indexado | `integration-service` | Baixa cardinalidade (4 valores) |
| `deployment_environment` | Label indexado | `dev` \| `prod` | Baixa cardinalidade (2 valores) |
| `severity_text` | Label indexado | `ERROR` \| `FATAL` | Baixa cardinalidade |
| `trace_id` | Structured Metadata | `4bf92f3577b34da6a3ce929d0e0e4736` | Correlaciona log → Tempo |
| `span_id` | Structured Metadata | `00f067aa0ba902b7` | Identifica span exato |
| `logger_name` | Structured Metadata | `c.f.i.service.CalibrationBookingService` | Origem do log |
| `exception_type` | Structured Metadata | `MetrikaClientException` | Classificação do erro |
| `body` | Corpo do log | Mensagem sanitizada | Máximo seguro, sem senhas/tokens |

---

## 5. Matriz de Ambientes: Desenvolvimento (`dev`) vs. Produção (`prod`)

| Dimensão | `docker-compose.observability.dev.yml` | `docker-compose.observability.prod.yml` |
|---|---|---|
| **Sampling de Traces** | `100%` (`always_on`) | Tail-sampling: `100%` erros + `100%` latência `>= 1s` + `15%` saudáveis |
| **Logs Centralizados** | Somente `ERROR` e `CRITICAL`/`FATAL` | Somente `ERROR` e `CRITICAL`/`FATAL` |
| **Rede & Exposição** | Portas de diagnóstico em `127.0.0.1` (`3000`, `4317`, `4318`, `9090`, `3200`, `3100`, `55679`) | Backends em rede `observability-internal` (`internal: true`); apenas Grafana e OTLP privado expostos |
| **Credenciais Grafana** | Padrão dev (`admin`/`admin` sobrescrevível) | Obrigatórias via env (`${GRAFANA_ADMIN_USER:?}`, `${GRAFANA_ADMIN_PASSWORD:?}`), sem login anônimo |
| **Limites de Recursos** | Flexíveis para máquina local | `deploy.resources.limits` explícitos (CPU/RAM) + `memory_limiter` no Collector |
| **Retenção** | Prometheus `3d`, Tempo `24h`, Loki `48h` | Prometheus `15d`, Tempo `168h` (7d), Loki `720h` (30d) |
| **Resiliência** | `restart: "no"` | `restart: unless-stopped` + `healthcheck` em todos os 5 serviços |
| **Volumes** | Volumes locais `dev_*` | Volumes nomeados persistentes `prod_*` |
