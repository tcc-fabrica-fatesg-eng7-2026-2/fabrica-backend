# Implementation Plan: Agendamento de Calibrações, Orquestração de Ciclo de Vida e Gestão de Certificados

**Branch**: `003-agendamento-certificados` | **Date**: 2026-11-29 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/003-agendamento-certificados/spec.md`

## Summary

Criar o terceiro microserviço do monorepo — `scheduling-service` (porta `8083`, banco isolado `scheduling_db`) — responsável por: sincronização CQRS de snapshots de instrumentos, departamentos, terceirizadas e instrumentadores; painel de vencimentos (`NO_PRAZO`, `CALIBRAR`, `ATRASADO`, `SEM_CRONOGRAMA`) e definição de cronograma inicial; rotina periódica (`@Scheduled`) e sob demanda de monitoramento de prazos sem duplicidade; gestão da máquina de estados de `AgendamentoCalibracao` (criação manual/automática, aprovação, cancelamento, reenvio); orquestração idempotente da Saga via Apache Kafka (`BookExternalCalibrationCommand`, `BookingSucceeded`, `BookingFailed`, `CertificateCollected`); validação técnica imutável de `CertificadoCalibracao` com encadeamento de certificados e emissão de `CalibrationConcluded`.

## Technical Context

**Language/Version**: Java 21 (LTS) com Apache Maven 3.9+ (módulo `scheduling-service` adicionado ao POM pai `com.fabrica:fabrica-backend:0.1.0-SNAPSHOT`)

**Primary Dependencies**: Spring Boot `3.2.0` (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`), `spring-kafka`, `jjwt` (`0.11.5`), `postgresql` (runtime), `h2` (test)

**Storage**: PostgreSQL 16 (`scheduling_db` via Docker Compose em dev); H2 em memória (`MODE=PostgreSQL`) nos testes automatizados

**Testing**: JUnit 5, `@SpringBootTest`, `MockMvc`, `spring-kafka-test` (`@EmbeddedKafka`)

**Target Platform**: Linux server / Docker Compose local (porta `8083`)

**Project Type**: Microserviço backend REST + consumidor CQRS + orquestrador Saga (produtor e consumidor Kafka) dentro do monorepo `fabrica-backend`

**Performance Goals**: Health check < 1s (SC-005); consultas de painel/agendamentos/certificados < 300ms p95; varredura de vencimentos < 5s para 1.200+ instrumentos em ambiente local

**Constraints**: Isolamento Database-per-Service (`scheduling_db`); desserialização Kafka desacoplada de classes Java externas (JSON puro via `StringDeserializer` + `ObjectMapper`); idempotência transacional via `eventos_processados`; segurança JWT stateless + isolamento multi-filial; erros RFC 7807

**Scale/Scope**: ~1.200+ instrumentos ativos gerando centenas a milhares de ciclos de calibração e certificados históricos por planta

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constitution (`v1.0.0`) | Avaliação Pré-Research | Avaliação Pós-Design (Phase 1) | Evidência / Mecanismo |
|---|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | PASS | `spec.md` validado (16/16); `research.md`, `data-model.md`, `contracts/` e `quickstart.md` produzidos antes do código. |
| **II. Bounded Context & Database-per-Service** | PASS | PASS | Banco isolado `scheduling_db`; snapshots CQRS locais atualizados exclusivamente via Kafka. |
| **III. Contratos Explícitos & RFC 7807** | PASS | PASS | OpenAPI 3.1 (`contracts/scheduling-openapi.yaml`, 11 paths `/api/v1`), JSON Schema (`contracts/scheduling-events.json`), erros via `ProblemDetail`. |
| **IV. Test-First (TDD)** | PASS | PASS | Testes de painel, monitoramento, máquina de estados, validação de certificados, idempotência e `@EmbeddedKafka` planejados em RED → GREEN. |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | PASS | `JwtTokenValidator` + `JwtAuthenticationFilter` stateless + isolamento por `filialId` (`-1` admin global). |
| **VI. Resiliência & ACL Externa** | N/A | N/A | Comunicação HTTP com o Metrika permanece isolada no `integration-service` (Spec `004`), acoplado apenas aos tópicos Kafka especificados. |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | PASS | Diário de bordo e métricas atualizados em `tcc1/Documentos auxiliares/`. |

**Resultado do Gate:** **APROVADO** — nenhuma violação da Constitution.

## Project Structure

### Documentation (this feature)

```text
specs/003-agendamento-certificados/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── checklists/
│   └── requirements.md
├── contracts/
│   ├── scheduling-openapi.yaml
│   └── scheduling-events.json
└── tasks.md                            # A ser gerado por /speckit-tasks
```

### Source Code (repository root)

```text
fabrica-backend/
├── pom.xml                             # Adicionar <module>scheduling-service</module>
└── scheduling-service/
    ├── pom.xml
    └── src/
        ├── main/
        │   ├── java/com/fabrica/scheduling/
        │   │   ├── SchedulingApplication.java
        │   │   ├── config/
        │   │   │   └── KafkaConfig.java
        │   │   ├── controller/
        │   │   │   ├── AgendamentoController.java
        │   │   │   ├── CertificadoController.java
        │   │   │   ├── HealthController.java
        │   │   │   ├── MonitoramentoController.java
        │   │   │   └── PainelVencimentoController.java
        │   │   ├── domain/
        │   │   │   ├── AgendamentoCalibracao.java
        │   │   │   ├── CertificadoCalibracao.java
        │   │   │   ├── DepartamentoSnapshot.java
        │   │   │   ├── EventoProcessado.java
        │   │   │   ├── InstrumentadorSnapshot.java
        │   │   │   ├── InstrumentoSnapshot.java
        │   │   │   ├── SituacaoPrazo.java
        │   │   │   ├── StatusAgendamento.java
        │   │   │   ├── StatusValidacaoCertificado.java
        │   │   │   ├── TerceirizadaSnapshot.java
        │   │   │   └── TipoOrigemAgendamento.java
        │   │   ├── dto/
        │   │   │   ├── AgendamentoResponse.java
        │   │   │   ├── AprovarAgendamentoRequest.java
        │   │   │   ├── CancelarAgendamentoRequest.java
        │   │   │   ├── CertificadoResponse.java
        │   │   │   ├── CreateAgendamentoRequest.java
        │   │   │   ├── HealthResponse.java
        │   │   │   ├── MonitoramentoExecucaoResponse.java
        │   │   │   ├── PageResponse.java
        │   │   │   ├── PainelVencimentoItemResponse.java
        │   │   │   ├── UpdateCronogramaRequest.java
        │   │   │   └── ValidarCertificadoRequest.java
        │   │   ├── exception/
        │   │   │   ├── AccessScopeDeniedException.java
        │   │   │   ├── BusinessRuleViolationException.java
        │   │   │   ├── GlobalExceptionHandler.java
        │   │   │   └── ResourceNotFoundException.java
        │   │   ├── messaging/
        │   │   │   ├── CqrsSnapshotConsumer.java
        │   │   │   ├── IntegrationEventConsumer.java
        │   │   │   ├── SagaEnvelope.java
        │   │   │   ├── SagaMessage.java
        │   │   │   ├── SagaPublisher.java
        │   │   │   └── SchedulingTopic.java
        │   │   ├── repository/
        │   │   │   ├── AgendamentoCalibracaoRepository.java
        │   │   │   ├── CertificadoCalibracaoRepository.java
        │   │   │   ├── DepartamentoSnapshotRepository.java
        │   │   │   ├── EventoProcessadoRepository.java
        │   │   │   ├── InstrumentadorSnapshotRepository.java
        │   │   │   ├── InstrumentoSnapshotRepository.java
        │   │   │   └── TerceirizadaSnapshotRepository.java
        │   │   ├── security/
        │   │   │   ├── AuthenticatedActor.java
        │   │   │   ├── JwtAuthenticationFilter.java
        │   │   │   ├── JwtTokenValidator.java
        │   │   │   └── SecurityConfig.java
        │   │   └── service/
        │   │       ├── AgendamentoService.java
        │   │       ├── CertificadoService.java
        │   │       ├── PainelVencimentoService.java
        │   │       ├── SagaOrchestratorService.java
        │   │       ├── SnapshotSyncService.java
        │   │       └── VencimentoMonitorService.java
        │   └── resources/
        │       └── application.yml
        └── test/
            ├── java/com/fabrica/scheduling/
            │   ├── controller/
            │   │   ├── AgendamentoControllerTest.java
            │   │   ├── CertificadoControllerTest.java
            │   │   ├── HealthControllerTest.java
            │   │   └── PainelAndMonitorControllerTest.java
            │   ├── messaging/
            │   │   └── SchedulingKafkaSagaIntegrationTest.java
            │   └── support/
            │       └── TestJwtFactory.java
            └── resources/
                └── application.yml
```

**Structure Decision**: Novo módulo Maven `scheduling-service` seguindo exatamente o padrão arquitetural das Specs `001` e `002`, mantendo produtores e consumidores Kafka desacoplados por JSON puro com controle transacional de idempotência (`EventoProcessado`).

## Complexity Tracking

Nenhuma violação da Constitution — seção não aplicável.
