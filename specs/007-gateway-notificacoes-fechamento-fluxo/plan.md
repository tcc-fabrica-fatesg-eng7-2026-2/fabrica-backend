# Implementation Plan: Fechamento do Fluxo de Calibração, API Gateway e Notificações Externas

**Branch**: `007-gateway-notificacoes-fechamento-fluxo` | **Date**: 2026-11-30 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/007-gateway-notificacoes-fechamento-fluxo/spec.md`

## Summary

Fechar os 5 itens práticos identificados na auditoria de completude funcional (proxy autenticado do PDF do certificado, propagação de cancelamento para o Metrika, rigor metrológico na validação `APROVADO`/`REPROVADO`, sincronização dinâmica de `DIAS_ANTECEDENCIA_AVISO`, importação em lote `.xlsx`/`.csv` da `AN-NR-MAN-1001` + `docker-compose.stack.yml`) e expandir a plataforma com dois novos módulos governados sob SDD: **`api-gateway`** (porta `8080`, Spring Cloud Gateway) e **`notification-service`** (porta `8085`, banco isolado `notification_db`, despacho via SMTP/Mailpit e Webhook HTTP externo).

## Technical Context

**Language/Version**: Java 21 (LTS), Maven 3.9+ multi-módulo, Spring Boot `3.2.0`

**New Dependencies**:
- `org.springframework.cloud:spring-cloud-dependencies:2023.0.3` (BOM no POM pai) + `spring-cloud-starter-gateway` no `api-gateway`
- `org.springframework.boot:spring-boot-starter-mail` no `notification-service`
- `org.apache.poi:poi-ooxml:5.2.5` no `equipment-service` (importação `.xlsx` da `AN-NR-MAN-1001`)

**New Modules**:
- `api-gateway` (porta `8080`, stateless, WebFlux/Netty, reutilizando `fabrica-platform-common`)
- `notification-service` (porta `8085`, `notification_db`, Flyway `V1__init.sql`, SMTP + Webhook + Kafka + OTel)

**Testing**: JUnit 5, `@SpringBootTest`, `MockMvc` / `WebTestClient`, `@EmbeddedKafka`, `FakeMetrikaServer` (HTTP real JDK 21) estendido com `DELETE /calibracoes/{id}` e `GET /calibracoes/{id}/certificado` (`application/pdf`), servidor Webhook embarcado (`HttpServer` JDK 21) e mock/stub de `JavaMailSender` para validação real de envios SMTP.

**Constraints**: Preservar 100% do isolamento Database-per-Service, manter todos os 56 testes existentes passando (ajustando apenas a asserção temporal em `SchedulingKafkaSagaIntegrationTest` para refletir a regra corrigida da US3 — `dataProximaCalibracao` avança após `APROVADO`), manter observabilidade OTel/Grafana da Spec `005` e padrões de hardening da Spec `006`.

## Constitution Check

*GATE: Must pass before implementation. Note explicit governance amendment required below.*

| Princípio da Constitution | Avaliação | Evidência / Mecanismo |
|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | `spec.md`, `checklists/requirements.md`, `research.md`, `data-model.md`, `contracts/spec007-openapi.yaml`, `contracts/spec007-events.json`, `quickstart.md` e `plan.md` produzidos antes do código. |
| **II. Bounded Context & Database-per-Service** | ⚠️ **EMENDA `v1.1.0` PROPOSTA** | A `Constitution v1.0.0` listava explicitamente 4 microserviços. A adição de `api-gateway` (borda stateless sem banco) e `notification-service` (5º Bounded Context com banco isolado `notification_db`) preserva 100% do isolamento, requerendo aprovação explícita da emenda `MINOR` (`v1.0.0 → v1.1.0`) conforme seção *Governance* + `ADR-007`. |
| **III. Contratos Explícitos & RFC 7807** | PASS | Todos os novos endpoints (`/certificado/pdf`, `/importacao`, `/notificacoes`, `/canais-notificacao`) e erros de borda do Gateway (`401`, `429`, `503`) padronizados em OpenAPI 3.1 + `application/problem+json`; novos eventos Kafka formalizados em `spec007-events.json`. |
| **IV. Test-First (TDD)** | PASS | Suítes TDD dedicadas para cada US (proxy PDF, cancelamento externo, regra `APROVADO`/`REPROVADO`, parâmetro dinâmico, importação `.xlsx`/`.csv`, `api-gateway` e `notification-service`). |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | Isolamento `filialId` no proxy PDF e notificações; `ADMINISTRADOR` em importação, canais e reenvio; pré-validação JWT + rate limit no Gateway; mascaramento de segredos SMTP/Webhook; `application-prod.yml` *fail-fast* e Dockerfiles non-root nos novos módulos. |
| **VI. Resiliência & ACL Externa** | PASS | Download PDF e cancelamento no Metrika encapsulados exclusivamente no `integration-service` (reauth `401` + retry + idempotência); notificações 100% desacopladas via Kafka + DLT sem bloquear a Saga. |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | `ADR-007` criado em `tcc1/Documentos auxiliares/03-registro-decisoes-adrs/` e atualização contínua de `01-diario-de-bordo-sdd.md` e `04-metricas-consumo-e-qualidade.md`. |

**Resultado do Gate:** **CONDICIONALMENTE APROVADO** — sujeito à aprovação humana da **Spec `007`** e da **emenda `Constitution v1.1.0`** (`ADR-007`) antes de iniciar `/speckit-tasks` e `/speckit-implement`.

## Project Structure

```text
fabrica-backend/
├── pom.xml                                                 # + <module>api-gateway</module>, <module>notification-service</module>, Spring Cloud BOM 2023.0.3, POI 5.2.5
├── docker-compose.stack.yml                                # Stack completa 1-comando (PG 5 DBs, Kafka, Mailpit, Metrika mock, 5 serviços + Gateway 8080)
├── infra/
│   ├── postgres/init-databases.sql                         # + CREATE DATABASE notification_db;
│   └── metrika/Dockerfile                                  # Build leve FastAPI/Uvicorn para ../system-api-mock/backend
├── .github/workflows/ci.yml                                # + validação dos 7 módulos e docker-compose.stack.yml
├── api-gateway/                                            # NOVO MÓDULO (porta 8080, Spring Cloud Gateway WebFlux)
│   ├── pom.xml
│   ├── Dockerfile                                          # Multi-stage JRE 21 alpine non-root
│   └── src/
│       ├── main/java/com/fabrica/gateway/
│       │   ├── ApiGatewayApplication.java
│       │   ├── controller/HealthController.java
│       │   ├── filter/CorrelationIdFilter.java
│       │   ├── filter/JwtEdgeAuthFilter.java               # Pré-validação JWT via fabrica-platform-common (401 RFC 7807)
│       │   ├── filter/InMemoryRateLimitFilter.java         # Token bucket (429 RFC 7807)
│       │   └── exception/GatewayErrorWebExceptionHandler.java # Erros de borda/downstream em RFC 7807 (503/504)
│       └── main/resources/
│           ├── application.yml                             # Rotas declarativas + CORS + OTel
│           ├── application-prod.yml                        # Fail-fast sem defaults inseguros
│           └── logback-spring.xml                          # ERROR-only OTLP + mascaramento
├── notification-service/                                   # NOVO MICROSERVIÇO (porta 8085, notification_db)
│   ├── pom.xml
│   ├── Dockerfile                                          # Multi-stage JRE 21 alpine non-root
│   └── src/
│       ├── main/java/com/fabrica/notification/
│       │   ├── NotificationApplication.java
│       │   ├── config/{SecurityConfig,KafkaConfig,OtelLogbackConfig}.java
│       │   ├── domain/{Notificacao,CanalNotificacao,DestinatarioSnapshot,EventoProcessado,CanalTipo,StatusNotificacao,TipoCanalConfig}.java
│       │   ├── repository/{Notificacao,CanalNotificacao,DestinatarioSnapshot,EventoProcessado}Repository.java
│       │   ├── dto/{NotificacaoResponse,CanalNotificacaoRequest,CanalNotificacaoResponse}.java
│       │   ├── client/{EmailNotificationSender,WebhookNotificationSender}.java
│       │   ├── service/{NotificationDispatchService,CanalNotificacaoService,DestinatarioSyncService}.java
│       │   ├── messaging/NotificationEventConsumer.java    # Consome iam.technician, scheduling.calibration, integration.calibration + DLT
│       │   ├── controller/{NotificacaoController,CanalNotificacaoController,HealthController}.java
│       │   └── exception/GlobalExceptionHandler.java
│       └── main/resources/
│           ├── application.yml
│           ├── application-prod.yml                        # Fail-fast (DB, JWT, SMTP obrigatórios)
│           ├── logback-spring.xml
│           └── db/migration/V1__init.sql                   # Schema notification_db
├── equipment-service/
│   └── src/main/java/com/fabrica/equipment/
│       ├── messaging/EquipmentTopic.java                   # + PARAMETER_EVENTS (equipment.parameter.events)
│       ├── service/ParametroService.java                   # + validação DIAS_ANTECEDENCIA_AVISO > 0 + publish ParameterUpdated
│       ├── service/InstrumentoImportService.java           # NOVO: importação .xlsx (AN-NR-MAN-1001) e .csv
│       └── controller/InstrumentoController.java           # + POST /api/v1/instrumentos/importacao
├── scheduling-service/
│   └── src/main/
│       ├── java/com/fabrica/scheduling/
│       │   ├── domain/ParametroSnapshot.java               # NOVO
│       │   ├── repository/ParametroSnapshotRepository.java # NOVO
│       │   ├── service/ParametroSnapshotResolver.java      # NOVO (resolução em lote filial -> global -> fallback)
│       │   ├── service/AgendamentoService.java             # + Outbox CancelExternalCalibrationCommand
│       │   ├── service/SagaOrchestratorService.java        # Remover avanço prematuro de dataProximaCalibracao + ignorar se CANCELADO
│       │   ├── service/CertificadoService.java             # Avançar dataProximaCalibracao só se APROVADO + reagendarCorretiva se REPROVADO
│       │   ├── service/VencimentoMonitorService.java       # Usar ParametroSnapshotResolver + publicar CalibrationDueDetected
│       │   ├── service/PainelVencimentoService.java        # Usar ParametroSnapshotResolver
│       │   └── messaging/CqrsSnapshotConsumer.java         # + listener equipment.parameter.events + cronograma inicial em InstrumentCreated/Updated
│       └── resources/db/migration/V2__parametro_snapshots.sql
└── integration-service/
    └── src/main/
        ├── java/com/fabrica/integration/
        │   ├── client/MetrikaApiClient.java                # + downloadCertificatePdf() + cancelCalibration()
        │   ├── service/CalibrationBookingService.java      # + handleCancelCommand() + downloadCertificatePdf()
        │   ├── messaging/SchedulingCommandsConsumer.java   # + rotear CancelExternalCalibrationCommand
        │   └── controller/IntegracaoController.java        # + GET /api/v1/integracoes/{agendamentoId}/certificado/pdf
        └── resources/db/migration/V2__cancelamento_indexes.sql
```

## Complexity Tracking

| Alteração Estrutural | Justificativa | Aprovação Requerida |
|---|---|---|
| Adição de `api-gateway` (porta `8080`) | Ponto único de entrada HTTP com validação JWT na borda, CORS centralizado, rate limiting e fallback RFC 7807 para simplificar integração com frontend e demonstração TCC. | Emenda `Constitution v1.1.0` + `ADR-007` |
| Adição de `notification-service` (`notification_db`, porta `8085`) | Isola responsabilidades de SMTP e Webhooks externos em Bounded Context próprio orientado a eventos Kafka, impedindo acoplamento ou latência de rede na Saga de calibração. | Emenda `Constitution v1.1.0` + `ADR-007` |
