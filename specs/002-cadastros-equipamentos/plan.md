# Implementation Plan: Cadastros de Filiais, Departamentos/Áreas, Terceirizadas e Instrumentos

**Branch**: `002-cadastros-equipamentos` | **Date**: 2026-11-29 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/002-cadastros-equipamentos/spec.md`

## Summary

Evoluir o microserviço `equipment-service` para ser a fonte de verdade dos cadastros industriais do sistema: CRUD completo com inativação lógica protegida de **Filiais**, **Departamentos/Áreas**, **Empresas Terceirizadas** e **Instrumentos de Medição** (cobrindo 100% dos campos cadastrais da planilha `AN-NR-MAN-1001 v 07`), gestão de **Parâmetros Operacionais** com precedência filial → global, segurança JWT stateless com RBAC e multi-filial, respostas de erro RFC 7807 e publicação pós-commit de eventos CQRS em 4 tópicos Kafka (`equipment.instrument.events`, `equipment.department.events`, `equipment.vendor.events`, `equipment.tenant.events`) para todos os instrumentos (automáticos e manuais).

## Technical Context

**Language/Version**: Java 21 (LTS) com Apache Maven 3.9+ (herdando POM pai `com.fabrica:fabrica-backend:0.1.0-SNAPSHOT`)

**Primary Dependencies**: Spring Boot `3.2.0` (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`), `spring-kafka`, `jjwt` (`0.11.5`), `postgresql` (runtime), `h2` (test)

**Storage**: PostgreSQL 16 (`equipment_db`, banco isolado via Docker Compose em dev); H2 em memória (`MODE=PostgreSQL`) nos testes automatizados

**Testing**: JUnit 5, `@SpringBootTest`, `MockMvc`, `spring-kafka-test` (`@EmbeddedKafka`)

**Target Platform**: Linux server / Docker Compose local (porta `8082` para `equipment-service`)

**Project Type**: Microserviço backend REST + produtor de eventos Kafka dentro do monorepo multi-módulo `fabrica-backend`

**Performance Goals**: Health check < 1s (SC-005); consultas paginadas e operações CRUD < 300ms p95 em ambiente local

**Constraints**: Isolamento Database-per-Service (`equipment_db`); validação stateless de JWT sem acesso ao `iam_db`; erros em `application/problem+json` (RFC 7807); unicidade de TAG e nome de departamento escopada por filial e unicidade global de CNPJ

**Scale/Scope**: Catálogo industrial de ~1.200+ instrumentos (conforme `AN-NR-MAN-1001`) distribuídos em múltiplas áreas e filiais

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constitution (`v1.0.0`) | Avaliação Pré-Research | Avaliação Pós-Design (Phase 1) | Evidência / Mecanismo |
|---|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | PASS | `spec.md` validado (16/16); `research.md`, `data-model.md`, `contracts/` e `quickstart.md` produzidos antes de qualquer alteração em Java. |
| **II. Bounded Context & Database-per-Service** | PASS | PASS | Banco isolado `equipment_db`; replicação CQRS exclusivamente via 4 tópicos Kafka (`equipment.*.events`). |
| **III. Contratos Explícitos & RFC 7807** | PASS | PASS | OpenAPI 3.1 em `contracts/equipment-openapi.yaml` (`/api/v1/...`), JSON Schema em `contracts/equipment-events.json` com envelope obrigatório, erros RFC 7807 via `ProblemDetail`. |
| **IV. Test-First (TDD)** | PASS | PASS | Todos os cenários US1–US4, integridade referencial, RBAC e `@EmbeddedKafka` planejados em TDD (RED → GREEN). |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | PASS | Filtro JWT stateless validando `tokenType=ACCESS`, RBAC (`ADMINISTRADOR`/`INSTRUMENTADOR`), isolamento por `filialId` (`-1` exclusivo admin global). |
| **VI. Resiliência & ACL Externa** | N/A | N/A | Integração com `system-api-mock` encapsulada no `integration-service` (Spec `004`). |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | PASS | Diário de bordo e métricas atualizados e versionados em `tcc1/Documentos auxiliares/`. |

**Resultado do Gate:** **APROVADO** — nenhuma violação da Constitution.

## Project Structure

### Documentation (this feature)

```text
specs/002-cadastros-equipamentos/
├── plan.md
├── research.md
├── data-model.md
├── quickstart.md
├── checklists/
│   └── requirements.md
├── contracts/
│   ├── equipment-openapi.yaml
│   └── equipment-events.json
└── tasks.md                            # A ser gerado por /speckit-tasks
```

### Source Code (repository root)

```text
fabrica-backend/equipment-service/
├── pom.xml                             # Migrado para herdar POM pai + security, validation, jjwt, postgresql
└── src/
    ├── main/
    │   ├── java/com/fabrica/equipment/
    │   │   ├── EquipmentApplication.java
    │   │   ├── config/
    │   │   │   ├── KafkaProducerConfig.java
    │   │   │   └── ParametroSeeder.java
    │   │   ├── controller/
    │   │   │   ├── DepartamentoController.java
    │   │   │   ├── FilialController.java
    │   │   │   ├── HealthController.java
    │   │   │   ├── InstrumentoController.java
    │   │   │   ├── ParametroController.java
    │   │   │   └── TerceirizadaController.java
    │   │   ├── domain/
    │   │   │   ├── ClassificacaoInstrumento.java
    │   │   │   ├── Departamento.java
    │   │   │   ├── EmpresaTerceirizada.java
    │   │   │   ├── Filial.java
    │   │   │   ├── FrequenciaCalibracao.java
    │   │   │   ├── Instrumento.java
    │   │   │   ├── ParametroListaValores.java
    │   │   │   ├── ParametroMetadado.java
    │   │   │   ├── ParametroValor.java
    │   │   │   └── TipoValor.java
    │   │   ├── dto/
    │   │   │   ├── CreateDepartamentoRequest.java
    │   │   │   ├── CreateFilialRequest.java
    │   │   │   ├── CreateInstrumentoRequest.java
    │   │   │   ├── CreateTerceirizadaRequest.java
    │   │   │   ├── DepartamentoResponse.java
    │   │   │   ├── FilialResponse.java
    │   │   │   ├── HealthResponse.java
    │   │   │   ├── InstrumentoResponse.java
    │   │   │   ├── PageResponse.java
    │   │   │   ├── ParametroResolvedResponse.java
    │   │   │   ├── TerceirizadaResponse.java
    │   │   │   ├── UpdateDepartamentoRequest.java
    │   │   │   ├── UpdateFilialRequest.java
    │   │   │   ├── UpdateInstrumentoRequest.java
    │   │   │   ├── UpdateTerceirizadaRequest.java
    │   │   │   └── UpsertParametroValorRequest.java
    │   │   ├── exception/
    │   │   │   ├── AccessScopeDeniedException.java
    │   │   │   ├── BusinessRuleViolationException.java
    │   │   │   ├── DuplicateResourceException.java
    │   │   │   ├── GlobalExceptionHandler.java
    │   │   │   └── ResourceNotFoundException.java
    │   │   ├── messaging/
    │   │   │   ├── EquipmentDomainEvent.java
    │   │   │   ├── EquipmentEventPublisher.java
    │   │   │   ├── EquipmentEventType.java
    │   │   │   └── EquipmentTopic.java
    │   │   ├── repository/
    │   │   │   ├── DepartamentoRepository.java
    │   │   │   ├── EmpresaTerceirizadaRepository.java
    │   │   │   ├── FilialRepository.java
    │   │   │   ├── InstrumentoRepository.java
    │   │   │   ├── ParametroListaValoresRepository.java
    │   │   │   ├── ParametroMetadadoRepository.java
    │   │   │   └── ParametroValorRepository.java
    │   │   ├── security/
    │   │   │   ├── AuthenticatedActor.java
    │   │   │   ├── JwtAuthenticationFilter.java
    │   │   │   ├── JwtTokenValidator.java
    │   │   │   └── SecurityConfig.java
    │   │   └── service/
    │   │       ├── DepartamentoService.java
    │   │       ├── FilialService.java
    │   │       ├── InstrumentoService.java
    │   │       ├── ParametroService.java
    │   │       └── TerceirizadaService.java
    │   └── resources/
    │       └── application.yml
    └── test/
        ├── java/com/fabrica/equipment/
        │   ├── controller/
        │   │   ├── DepartamentoControllerTest.java
        │   │   ├── FilialControllerTest.java
        │   │   ├── HealthControllerTest.java
        │   │   ├── InstrumentoControllerTest.java
        │   │   ├── ParametroControllerTest.java
        │   │   └── TerceirizadaControllerTest.java
        │   ├── messaging/
        │   │   └── EquipmentEventPublisherTest.java
        │   ├── repository/
        │   │   └── EquipmentRepositoryTest.java
        │   └── support/
        │       └── TestJwtFactory.java
        └── resources/
            └── application.yml
```

**Structure Decision**: Reaproveitamento da estrutura em camadas do módulo `equipment-service` alinhada ao padrão estabelecido no `iam-service` (Spec `001`), herdando o POM pai da raiz e utilizando `PageResponse<T>` genérico para manter consistência de paginação entre todos os recursos.

## Complexity Tracking

Nenhuma violação da Constitution — seção não aplicável.
