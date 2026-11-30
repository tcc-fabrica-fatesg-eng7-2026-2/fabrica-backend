# Implementation Plan: Gestão de Identidade e Cadastro de Instrumentadores

**Branch**: `001-iam-instrumentadores` | **Date**: 2026-11-29 | **Spec**: [spec.md](spec.md)

**Input**: Feature specification from `/specs/001-iam-instrumentadores/spec.md`

## Summary

Evoluir o microserviço `iam-service` (e estruturar o POM pai multi-módulo + `docker-compose.yml` compartilhado da raiz) para entregar autenticação e renovação de sessão via JWT com filtro de segurança ativo, verificação pública de disponibilidade (`/api/v1/health`), consulta de perfil próprio (`/api/v1/auth/me`), CRUD completo com inativação lógica de instrumentadores (`/api/v1/instrumentadores`), isolamento RBAC/multi-filial, respostas de erro padronizadas em RFC 7807 (`ProblemDetail`) e publicação de eventos de ciclo de vida no tópico Kafka `iam.technician.events`.

## Technical Context

**Language/Version**: Java 21 (LTS) com Apache Maven 3.9+

**Primary Dependencies**: Spring Boot `3.2.0` (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-security`, `spring-boot-starter-validation`), `spring-kafka`, `jjwt` (`0.11.5`), `postgresql` (runtime), `h2` (test)

**Storage**: PostgreSQL 16 (`iam_db`, banco isolado via Docker Compose em desenvolvimento); H2 em memória em modo de compatibilidade PostgreSQL (`MODE=PostgreSQL`) nos testes automatizados

**Testing**: JUnit 5, Spring Boot Test (`@SpringBootTest`, `@WebMvcTest`, `@DataJpaTest`), `MockMvc`, `spring-kafka-test` (`@EmbeddedKafka`)

**Target Platform**: Linux server / Docker Compose local (porta `8081` para `iam-service`, `5432` para PostgreSQL, `9092` para Kafka KRaft)

**Project Type**: Microserviço backend REST + produtor de eventos Kafka dentro de repositório Maven multi-módulo (`fabrica-backend`)

**Performance Goals**: Health check < 1s (SC-005); operações de login e CRUD de instrumentadores < 300ms p95 em ambiente local

**Constraints**: Isolamento estrito Database-per-Service (`iam_db`); zero exposição de senhas/hashes em respostas, logs ou eventos; erros estritamente em `application/problem+json` (RFC 7807); compatibilidade com execução offline de testes via `mvn test`

**Scale/Scope**: Escopo acadêmico/industrial multi-filial (dezenas a centenas de instrumentadores e administradores distribuídos por unidades fabris)

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| Princípio da Constitution (`v1.0.0`) | Avaliação Pré-Research | Avaliação Pós-Design (Phase 1) | Evidência / Mecanismo |
|---|---|---|---|
| **I. Spec-First Obrigatório (SDD)** | PASS | PASS | `spec.md` aprovado (16/16 checklist); `research.md`, `data-model.md`, `contracts/` e `quickstart.md` produzidos antes de qualquer código. |
| **II. Bounded Context & Database-per-Service** | PASS | PASS | `iam-service` utiliza exclusivamente `iam_db`; integração com `scheduling-service` exclusivamente via tópico Kafka `iam.technician.events`. |
| **III. Contratos Explícitos & RFC 7807** | PASS | PASS | OpenAPI 3.1 em `contracts/iam-openapi.yaml` (`/api/v1/...`), JSON Schema em `contracts/iam-technician-events.json` com metadados obrigatórios, erros via `ProblemDetail` (`application/problem+json`). |
| **IV. Test-First (TDD)** | PASS | PASS | Todos os cenários US1–US4 e edge cases mapeados para testes `MockMvc`, JPA, `JwtService` e `@EmbeddedKafka` em H2 antes da implementação. |
| **V. Segurança, RBAC & Multi-Tenancy** | PASS | PASS | `JwtAuthenticationFilter` ativo, separação `ACCESS`/`REFRESH`, checagem de usuário `ativo`, RBAC `ADMINISTRADOR`/`INSTRUMENTADOR`, isolamento por `filialId` (`-1` exclusivo para admin global), BCrypt sem exposição de segredos. |
| **VI. Resiliência & ACL Externa** | N/A | N/A | Não há integração com API externa nesta spec (`integration-service` é tratado na Spec `004`). |
| **VII. Rastreabilidade Acadêmica (TCC)** | PASS | PASS | Diário de bordo, métricas e decisões técnicas registrados e versionados em `tcc1/Documentos auxiliares/`. |

**Resultado do Gate:** **APROVADO** — nenhuma violação da Constitution.

## Project Structure

### Documentation (this feature)

```text
specs/001-iam-instrumentadores/
├── plan.md                                 # Este plano técnico
├── research.md                             # Decisões técnicas e reconciliação brownfield
├── data-model.md                           # Entidade Instrumentador, invariantes e estados
├── quickstart.md                           # Guia executável de validação ponta a ponta
├── checklists/
│   └── requirements.md                     # Checklist de qualidade da especificação (16/16)
├── contracts/
│   ├── iam-openapi.yaml                    # Contrato REST OpenAPI 3.1 (/api/v1)
│   └── iam-technician-events.json          # Contrato JSON Schema Kafka (iam.technician.events)
└── tasks.md                                # A ser gerado por /speckit-tasks
```

### Source Code (repository root)

```text
fabrica-backend/
├── pom.xml                                 # POM pai multi-módulo (Java 21, Spring Boot 3.2.0)
├── docker-compose.yml                      # PostgreSQL 16 (4 bancos isolados) + Kafka KRaft
├── infra/
│   └── postgres/
│       └── init-databases.sql              # Script de criação de iam_db, equipment_db, scheduling_db, integration_db
├── equipment-service/                      # Módulo existente (preservado; evoluído na Spec 002)
└── iam-service/
    ├── pom.xml                             # Submódulo herdando POM pai + validation + postgresql + spring-kafka
    └── src/
        ├── main/
        │   ├── java/com/fabrica/iam/
        │   │   ├── IamApplication.java
        │   │   ├── config/
        │   │   │   ├── DataSeeder.java
        │   │   │   ├── KafkaProducerConfig.java
        │   │   │   └── PasswordEncoderConfig.java
        │   │   ├── controller/
        │   │   │   ├── AuthController.java
        │   │   │   ├── HealthController.java
        │   │   │   └── InstrumentadorController.java
        │   │   ├── domain/
        │   │   │   ├── Instrumentador.java
        │   │   │   └── Role.java
        │   │   ├── dto/
        │   │   │   ├── AuthResponse.java
        │   │   │   ├── CreateInstrumentadorRequest.java
        │   │   │   ├── HealthResponse.java
        │   │   │   ├── InstrumentadorPageResponse.java
        │   │   │   ├── InstrumentadorResponse.java
        │   │   │   ├── LoginRequest.java
        │   │   │   ├── RefreshTokenRequest.java
        │   │   │   └── UpdateInstrumentadorRequest.java
        │   │   ├── exception/
        │   │   │   ├── AccessScopeDeniedException.java
        │   │   │   ├── BusinessRuleViolationException.java
        │   │   │   ├── DuplicateResourceException.java
        │   │   │   ├── GlobalExceptionHandler.java
        │   │   │   ├── InvalidCredentialsException.java
        │   │   │   └── ResourceNotFoundException.java
        │   │   ├── messaging/
        │   │   │   ├── TechnicianEvent.java
        │   │   │   ├── TechnicianEventPayload.java
        │   │   │   ├── TechnicianEventPublisher.java
        │   │   │   └── TechnicianEventType.java
        │   │   ├── repository/
        │   │   │   └── InstrumentadorRepository.java
        │   │   ├── security/
        │   │   │   ├── AuthenticatedActor.java
        │   │   │   ├── JwtAuthenticationFilter.java
        │   │   │   ├── JwtService.java
        │   │   │   └── SecurityConfig.java
        │   │   └── service/
        │   │       ├── AuthService.java
        │   │       └── InstrumentadorService.java
        │   └── resources/
        │       └── application.yml
        └── test/
            ├── java/com/fabrica/iam/
            │   ├── controller/
            │   │   ├── AuthControllerTest.java
            │   │   ├── HealthControllerTest.java
            │   │   └── InstrumentadorControllerTest.java
            │   ├── messaging/
            │   │   └── TechnicianEventPublisherTest.java
            │   ├── repository/
            │   │   └── InstrumentadorRepositoryTest.java
            │   └── security/
            │       └── JwtServiceTest.java
            └── resources/
                └── application.yml
```

**Structure Decision**: Arquitetura Maven multi-módulo na raiz do `fabrica-backend` (removendo o esqueleto órfão `src/` raiz em Spring Boot `4.1.0`), mantendo cada microserviço em sua subpasta com estrutura padrão Spring Boot em camadas (`controller`, `service`, `domain`, `repository`, `dto`, `security`, `messaging`, `exception`, `config`). O `equipment-service` permanece intacto nesta spec e será migrado/evoluído na Spec `002`.

## Complexity Tracking

Nenhuma violação da Constitution — seção não aplicável.
