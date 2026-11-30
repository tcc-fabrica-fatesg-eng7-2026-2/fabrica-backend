# Implementation Plan: Observabilidade Distribuída (Traces, Métricas e Logs Críticos) com OpenTelemetry e Grafana

**Branch**: `005-observabilidade-otel-grafana` | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/005-observabilidade-otel-grafana/spec.md`

## Summary

Dotar os quatro microserviços do `fabrica-backend` (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) de **observabilidade unificada nos 3 pilares** — **Traces distribuídos** (HTTP + Kafka + Metrika), **Métricas** (RED, JVM, HikariCP, Kafka e métricas customizadas de domínio `fabrica.*`) e **Logs estruturados inicialmente restritos a `ERROR` e `CRITICAL`/`FATAL`** — utilizando **OpenTelemetry (OTLP + Collector)** e **Grafana LGTM Stack (Tempo, Prometheus, Loki e Grafana provisionado como código)**, com **Docker Composes estritamente separados para desenvolvimento (`docker-compose.observability.dev.yml`) e produção (`docker-compose.observability.prod.yml`)**.

## Technical Context

**Language/Version**: Java 21 (LTS), Maven 3.9+ multi-módulo, Spring Boot `3.2.0` + Docker Compose v2

**Primary Dependencies (App)**: `spring-boot-starter-actuator`, `micrometer-tracing-bridge-otel`, `opentelemetry-exporter-otlp`, `micrometer-registry-otlp`, `opentelemetry-logback-appender-1.0` (gerenciados no `pom.xml` pai; zero acoplamento de código de domínio entre microserviços)

**Observability Stack (Infra)**: `otel/opentelemetry-collector-contrib:0.114.0`, `grafana/tempo:2.6.1`, `prom/prometheus:v2.55.1` (`--web.enable-otlp-receiver`), `grafana/loki:3.2.1` (`/otlp` nativo + structured metadata), `grafana/grafana:11.3.0` (datasources + dashboards provisionados em YAML/JSON)

**Testing**: JUnit 5, `@SpringBootTest`, `MeterRegistry` assertions, testes unitários de filtro Logback (`ThresholdFilter` `ERROR` + sanitizador de segredos), propagação `Observation` em Kafka/RestClient e validação automatizada `docker compose config -q` para `dev` e `prod`

**Target Platform**: Linux / Docker Compose (ambientes `dev` e `prod` segregados) sem colisão com portas existentes (`5432`, `8000`, `8081`–`8084`, `9092`)

**Performance Goals**: Exportação OTLP assíncrona, em lote e *fail-open* (indisponibilidade do Collector não impacta disponibilidade ou latência de negócio); suíte `mvn test -B` mantida rápida com exportação externa desabilitada em `test`

**Constraints**: Logs centralizados inicialmente filtrados em `ERROR` e `CRITICAL`/`FATAL` em **duas camadas** (Logback + OTel Collector); sanitização dupla de credenciais/tokens (Constitution Princípio V); produção com rede interna isolada, credenciais obrigatórias via env, limites CPU/RAM e *tail-based sampling* preservando 100% dos erros

**Scale/Scope**: 4 microserviços + 5 serviços de observabilidade (OTel Collector, Tempo, Prometheus, Loki, Grafana), 2 composes segregados (`dev` e `prod`) e 2 dashboards Grafana pré-provisionados

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constitution (`v1.0.0`) | Avaliação Pré-Research | Avaliação Pós-Design (Phase 1) | Evidência / Mecanismo |
|---|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | PASS | `spec.md` (16/16 checklist PASS), `research.md`, `data-model.md`, `contracts/observability-contracts.yaml` e `quickstart.md` produzidos antes de qualquer alteração de código ou infra. |
| **II. Bounded Context & Database-per-Service** | PASS | PASS | Nenhum acoplamento de banco ou domínio entre os 4 serviços; telemetria via protocolo aberto OTLP independente de banco. |
| **III. Contratos Explícitos & RFC 7807** | PASS | PASS | Contrato formal de sinais, atributos, métricas, filtragem e redaction em `contracts/observability-contracts.yaml`; nenhuma alteração nos contratos REST `/api/v1` nem nos envelopes Kafka. |
| **IV. Test-First (TDD)** | PASS | PASS | Testes automatizados planejados em RED → GREEN cobrindo métricas `fabrica.*`, filtro Logback `ERROR`-only, sanitização de tokens/senhas, propagação de observação e validação `docker compose config` (`dev` e `prod`). |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | PASS | Sanitização dupla de `Bearer`/senhas/segredos (Logback + OTel Collector), nenhum endpoint `/actuator/prometheus` exposto publicamente (push OTLP), credenciais obrigatórias e rede interna isolada no compose de produção. |
| **VI. Resiliência & ACL Externa** | PASS | PASS | Exportação OTLP não bloqueante (*fail-open*), `memory_limiter` + `sending_queue` no Collector, spans de saída instrumentados no `MetrikaApiClient` via `RestClient.Builder`. |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | PASS | `ADR-005` criado + atualização de `01-diario-de-bordo-sdd.md` e `04-metricas-consumo-e-qualidade.md` em `tcc1/Documentos auxiliares/`. |

**Resultado do Gate:** **APROVADO** — conformidade integral nos 7/7 princípios da Constitution (`v1.0.0`).

> **Nota de Governança:** Caso a equipe deseje elevar observabilidade a um Princípio VIII na `Constitution v1.1.0`, o *Procedimento de Emenda* será acionado após aprovação do time (com `ADR-005` já registrado).

## Project Structure

### Documentation (this feature)

```text
specs/005-observabilidade-otel-grafana/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── checklists/
│   └── requirements.md
├── contracts/
│   └── observability-contracts.yaml
└── tasks.md                            # A ser gerado por /speckit-tasks após revisão
```

### Infrastructure & Source Code (repository root)

```text
fabrica-backend/
├── pom.xml                                                 # Gestão de versões OTel/Micrometer no parent POM
├── docker-compose.yml                                      # Preservado (Postgres + Kafka) + rede compartilhada fabrica-net
├── docker-compose.observability.dev.yml                    # Compose DEV: 100% sampling, portas localhost, retenção curta
├── docker-compose.observability.prod.yml                   # Compose PROD: rede interna, creds obrigatórias, tail-sampling, limites CPU/RAM
├── .env.observability.prod.example                         # Template de variáveis obrigatórias de produção (sem segredos reais)
├── infra/
│   └── observability/
│       ├── dev/
│       │   ├── otel-collector-config.yaml                  # 100% traces, filter logs >= ERROR, redact secrets, zPages
│       │   ├── tempo.yaml                                  # Retenção 24h, OTLP gRPC
│       │   ├── prometheus.yml                              # Retenção 3d, OTLP receiver + exemplars
│       │   └── loki-config.yaml                            # Retenção 48h, OTLP nativo + structured_metadata
│       ├── prod/
│       │   ├── otel-collector-config.yaml                  # memory_limiter, tail_sampling (100% erro/lento + 15% ok), filter logs >= ERROR, redact secrets
│       │   ├── tempo.yaml                                  # Retenção 168h (7d), limites de ingestão
│       │   ├── prometheus.yml                              # Retenção 15d, OTLP receiver + exemplars
│       │   └── loki-config.yaml                            # Retenção 720h (30d), OTLP nativo + limites de taxa
│       └── grafana/
│           └── provisioning/
│               ├── datasources/
│               │   └── datasources.yaml                    # Prometheus ↔ Tempo ↔ Loki correlacionados
│               └── dashboards/
│                   ├── dashboards.yaml                     # Provider de dashboards
│                   ├── fabrica-overview.json               # Dashboard 1: RED, latência p95/p99, JVM, HikariCP
│                   └── fabrica-saga-integration.json       # Dashboard 2: Kafka Saga, Polling Metrika, DLQ e Logs ERROR/CRITICAL
├── iam-service/
│   ├── pom.xml                                             # Dependências OTel + Actuator + Logback OTLP
│   └── src/
│       ├── main/java/com/fabrica/iam/config/               # KafkaTemplate.setObservationEnabled(true) + OTel Logback bridge
│       ├── main/resources/
│       │   ├── application.yml                             # Config OTLP traces/metrics + resource attributes
│       │   └── logback-spring.xml                          # Console com traceId/spanId + OTLP appender filtrado em ERROR + redaction
│       └── test/resources/application.yml                  # Telemetria externa desabilitada nos testes
├── equipment-service/
│   ├── pom.xml
│   └── src/                                                # Mesmo padrão OTel + Kafka observation + logback ERROR-only
├── scheduling-service/
│   ├── pom.xml
│   └── src/                                                # OTel + Kafka producer/consumer observation + métricas customizadas fabrica.calibration.* + logback ERROR-only + testes
└── integration-service/
    ├── pom.xml
    └── src/                                                # OTel + RestClient.Builder observation + Kafka observation + métricas customizadas fabrica.integration.* + logback ERROR-only + testes
```

**Structure Decision**: Manter a infraestrutura de observabilidade estritamente segregada em `infra/observability/dev/` e `infra/observability/prod/` com dois arquivos Compose na raiz (`docker-compose.observability.dev.yml` e `docker-compose.observability.prod.yml`), compartilhando apenas o provisionamento de datasources/dashboards do Grafana em `infra/observability/grafana/provisioning/`. Nos 4 microserviços, cada módulo recebe instrumentação padrão OpenTelemetry + Micrometer Observation + `logback-spring.xml` (com `ThresholdFilter` em `ERROR` e mascaramento de segredos), mantendo total independência entre Bounded Contexts.

## Complexity Tracking

Nenhuma violação da Constitution — seção não aplicável.
