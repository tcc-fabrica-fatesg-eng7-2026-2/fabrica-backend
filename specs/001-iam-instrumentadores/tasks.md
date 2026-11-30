# Tasks: Gestão de Identidade e Cadastro de Instrumentadores

**Input**: Design documents from `/specs/001-iam-instrumentadores/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/iam-openapi.yaml`, `contracts/iam-technician-events.json`, `quickstart.md`

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated tests written and verified failing before production code.

**Organization**: Tasks are grouped by phase and by User Story (`US1`–`US4`) to enable independent implementation and verification of each increment.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`, `[US2]`, `[US3]`, `[US4]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup (Shared Infrastructure)

**Purpose**: Padronizar build Maven multi-módulo na raiz (Java 21, Spring Boot 3.2.0), subir infraestrutura compartilhada Docker Compose (PostgreSQL 16 + Kafka KRaft) e alinhar dependências do `iam-service`.

- [ ] T001 Substituir `pom.xml` órfão da raiz por POM agregador multi-módulo (`com.fabrica:fabrica-backend`, Java 21, Spring Boot `3.2.0`, módulos `iam-service` e `equipment-service`) e remover diretório `src/` raiz não utilizado em `pom.xml`
- [ ] T002 [P] Criar `docker-compose.yml` com PostgreSQL 16 (montando script de inicialização) e Apache Kafka em modo KRaft na raiz em `docker-compose.yml`
- [ ] T003 [P] Criar script de provisionamento dos 4 bancos isolados (`iam_db`, `equipment_db`, `scheduling_db`, `integration_db`) em `infra/postgres/init-databases.sql`
- [ ] T004 Atualizar `iam-service/pom.xml` herdando o POM pai da raiz e adicionando `spring-boot-starter-validation`, `org.postgresql:postgresql`, `spring-kafka`, `spring-kafka-test` e `com.h2database:h2` (escopo `test`) em `iam-service/pom.xml`
- [ ] T005 [P] Configurar datasource PostgreSQL (`iam_db`), Kafka e propriedades JWT/seed em `iam-service/src/main/resources/application.yml` e perfil de testes com H2 (`MODE=PostgreSQL`) + EmbeddedKafka em `iam-service/src/test/resources/application.yml`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Núcleo de domínio, persistência, tratamento de erros RFC 7807, segurança JWT/RBAC e seed administrativo que bloqueiam todas as User Stories.

**⚠️ CRITICAL**: Nenhuma User Story deve iniciar antes da conclusão desta fase.

- [ ] T006 [P] Refatorar enum `Role` com valores `ADMINISTRADOR` e `INSTRUMENTADOR` conforme `data-model.md` (`Instrumentador.role`) em `iam-service/src/main/java/com/fabrica/iam/domain/Role.java`
- [ ] T007 Criar entidade JPA `Instrumentador` mapeando a tabela `instrumentadores`, índices e todas as restrições canônicas de `data-model.md` (`Instrumentador.id`, `Instrumentador.nome`, `Instrumentador.matricula`, `Instrumentador.email`, `Instrumentador.telefone`, `Instrumentador.login`, `Instrumentador.senhaHash`, `Instrumentador.role`, `Instrumentador.filialId`, `Instrumentador.ativo`, `Instrumentador.createdAt`, `Instrumentador.updatedAt`) em `iam-service/src/main/java/com/fabrica/iam/domain/Instrumentador.java`
- [ ] T008 Criar `InstrumentadorRepository` estendendo `JpaRepository` e `JpaSpecificationExecutor` com consultas case-insensitive (`findByLoginIgnoreCase`, `existsByLoginIgnoreCase`, `existsByEmailIgnoreCase`, `existsByMatricula`, `countByRoleAndAtivoTrue`) em `iam-service/src/main/java/com/fabrica/iam/repository/InstrumentadorRepository.java`
- [ ] T009 [P] Criar exceções de domínio (`InvalidCredentialsException`, `AccessScopeDeniedException`, `DuplicateResourceException`, `BusinessRuleViolationException`, `ResourceNotFoundException`) e `GlobalExceptionHandler` retornando `ProblemDetail` (`application/problem+json`, RFC 7807) com array `errors` para validação (`422`), `400`, `401`, `403`, `404` e `409` em `iam-service/src/main/java/com/fabrica/iam/exception/GlobalExceptionHandler.java`
- [ ] T010 [P] Criar record `AuthenticatedActor` e evoluir `JwtService` com separação de `tokenType` (`ACCESS` vs `REFRESH`), claims `uid`, `role`, `filialId` e validação de assinatura/expiração/tipo em `iam-service/src/main/java/com/fabrica/iam/security/JwtService.java`
- [ ] T011 Implementar `JwtAuthenticationFilter` validando Bearer token (`tokenType == ACCESS`) e status ativo de `Instrumentador.ativo` (conforme `data-model.md`) via `InstrumentadorRepository`, e atualizar `SecurityConfig` liberando `/api/v1/health`, `/api/v1/auth/login`, `/api/v1/auth/refresh` e protegendo demais rotas em `iam-service/src/main/java/com/fabrica/iam/security/JwtAuthenticationFilter.java` e `iam-service/src/main/java/com/fabrica/iam/security/SecurityConfig.java`
- [ ] T012 Atualizar `DataSeeder` para criar o administrador padrão quando não existir nenhum `ADMINISTRADOR`, respeitando `data-model.md` (`Instrumentador.nome`, `Instrumentador.matricula`, `Instrumentador.email`, `Instrumentador.login`, `Instrumentador.senhaHash` via senha configurável >= 6 caracteres, `Instrumentador.role`, `Instrumentador.filialId`, `Instrumentador.ativo`) em `iam-service/src/main/java/com/fabrica/iam/config/DataSeeder.java`

**Checkpoint**: Fundação pronta — User Stories 1 a 4 podem ser implementadas e validadas em incrementos independentes.

---

## Phase 3: User Story 1 - Cadastro e Gestão de Instrumentadores (Priority: P1) 🎯 MVP

**Goal**: Permitir que administradores cadastrem, listem com filtros/paginação, consultem, atualizem e inativem logicamente instrumentadores, aplicando unicidade case-insensitive, RBAC, isolamento multi-filial e proteção contra auto-inativação ou remoção do último administrador.

**Independent Test**: Executar `InstrumentadorRepositoryTest` e `InstrumentadorControllerTest` (`MockMvc` autenticando via `JwtService`) cobrindo CRUD completo, filtros, conflitos `409`, validação `422`, bloqueios `403` e inativação lógica `204` sem exposição de senha.

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T013 [P] [US1] Escrever testes de repositório cobrindo seed inicial, unicidade case-insensitive de login/e-mail, unicidade de matrícula e contagem de administradores ativos em `iam-service/src/test/java/com/fabrica/iam/repository/InstrumentadorRepositoryTest.java`
- [ ] T014 [P] [US1] Escrever testes de contrato e integração `MockMvc` para `GET/POST /api/v1/instrumentadores` e `GET/PATCH/DELETE /api/v1/instrumentadores/{id}` (cenários de aceitação 1–5 de US1, edge cases de duplicidade case-insensitive, auto-inativação, último administrador ativo, RBAC `INSTRUMENTADOR` vs `ADMINISTRADOR`, isolamento de filial, `422`/`409`/`403`/`404` em `application/problem+json` e ausência de senha na resposta) em `iam-service/src/test/java/com/fabrica/iam/controller/InstrumentadorControllerTest.java`

### Implementation for User Story 1

- [ ] T015 [P] [US1] Criar DTOs `CreateInstrumentadorRequest`, `UpdateInstrumentadorRequest`, `InstrumentadorResponse` e `InstrumentadorPageResponse` alinhados a `contracts/iam-openapi.yaml` e às restrições canônicas de `data-model.md` (`Instrumentador.id`, `Instrumentador.nome`, `Instrumentador.matricula`, `Instrumentador.email`, `Instrumentador.telefone`, `Instrumentador.login`, `Instrumentador.senhaHash` via entrada write-only `senha`, `Instrumentador.role`, `Instrumentador.filialId`, `Instrumentador.ativo`, `Instrumentador.createdAt`, `Instrumentador.updatedAt`) em `iam-service/src/main/java/com/fabrica/iam/dto/`
- [ ] T016 [US1] Implementar `InstrumentadorService` (normalização case-insensitive de `Instrumentador.login` e `Instrumentador.email`, checagem de unicidade com `Instrumentador.matricula`, hash BCrypt de `Instrumentador.senhaHash`, regras de escopo multi-filial para `Instrumentador.filialId` e `Instrumentador.role`, busca paginada via `Specification`, inativação lógica de `Instrumentador.ativo`, proteção contra auto-inativação e contra inativação/rebaixamento do último administrador ativo, conforme `data-model.md`) em `iam-service/src/main/java/com/fabrica/iam/service/InstrumentadorService.java`
- [ ] T017 [US1] Implementar `InstrumentadorController` expondo `GET`, `POST`, `GET /{id}`, `PATCH /{id}` e `DELETE /{id}` sob `/api/v1/instrumentadores` conforme `contracts/iam-openapi.yaml` em `iam-service/src/main/java/com/fabrica/iam/controller/InstrumentadorController.java`

**Checkpoint**: User Story 1 (MVP) 100% funcional e verificável de forma independente.

---

## Phase 4: User Story 2 - Autenticação, Renovação de Sessão e Controle de Acesso (Priority: P1)

**Goal**: Garantir login de usuários ativos, renovação de sessão via refresh token dedicado, bloqueio de credenciais inválidas ou contas inativas (inclusive bloqueio imediato de tokens existentes após inativação) e respostas de erro RFC 7807.

**Independent Test**: Executar `JwtServiceTest` e `AuthControllerTest` validando login, refresh, rejeição de token de tipo incorreto, recusa de usuário inativo e bloqueio de rota protegida após inativação.

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T018 [P] [US2] Atualizar e expandir `JwtServiceTest` cobrindo geração/validação de `ACCESS` e `REFRESH`, claims `uid`/`role`/`filialId`, expiração e rejeição de `REFRESH` como `ACCESS` (e vice-versa) em `iam-service/src/test/java/com/fabrica/iam/security/JwtServiceTest.java`
- [ ] T019 [P] [US2] Atualizar e expandir `AuthControllerTest` cobrindo `POST /api/v1/auth/login` e `POST /api/v1/auth/refresh` (admin seed, login case-insensitive, senha inválida `401` RFC 7807, usuário inativo `401`, renovação válida, recusa de access token em `/refresh`, bloqueio imediato de sessão ativa após inativação) em `iam-service/src/test/java/com/fabrica/iam/controller/AuthControllerTest.java`

### Implementation for User Story 2

- [ ] T020 [P] [US2] Atualizar DTOs `LoginRequest`, `RefreshTokenRequest` e `AuthResponse` (`accessToken`, `refreshToken`, `tokenType`, `expiresInSeconds`) com validações Bean Validation conforme `contracts/iam-openapi.yaml` em `iam-service/src/main/java/com/fabrica/iam/dto/`
- [ ] T021 [US2] Implementar `AuthService` (busca case-insensitive de `Instrumentador.login`, verificação de `Instrumentador.ativo` e `Instrumentador.senhaHash` conforme `data-model.md`, emissão e renovação de tokens via `JwtService`) em `iam-service/src/main/java/com/fabrica/iam/service/AuthService.java`
- [ ] T022 [US2] Refatorar `AuthController` para `/api/v1/auth/login` e `/api/v1/auth/refresh` delegando a `AuthService` conforme `contracts/iam-openapi.yaml` em `iam-service/src/main/java/com/fabrica/iam/controller/AuthController.java`

**Checkpoint**: User Stories 1 e 2 (escopo P1 completo) funcionais e independentemente testáveis.

---

## Phase 5: User Story 3 - Consulta de Perfil Próprio e Verificação de Disponibilidade (Priority: P2)

**Goal**: Expor verificação pública de disponibilidade (`/api/v1/health`) e consulta de dados cadastrais do próprio usuário autenticado (`/api/v1/auth/me`) sem exposição de senha.

**Independent Test**: Executar `HealthControllerTest` (sem autenticação, resposta `200 OK` < 1s) e testes de `GET /api/v1/auth/me` em `AuthControllerTest`.

### Tests for User Story 3 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T023 [P] [US3] Escrever testes `MockMvc` para `GET /api/v1/health` validando acesso público, `status=UP`, `service=iam-service`, `timestamp` ISO-8601 e latência < 1s em `iam-service/src/test/java/com/fabrica/iam/controller/HealthControllerTest.java`
- [ ] T024 [P] [US3] Adicionar testes `MockMvc` para `GET /api/v1/auth/me` (perfil próprio para `ADMINISTRADOR` e `INSTRUMENTADOR` sem campos de senha; `401` RFC 7807 para requisição sem token ou de usuário inativado) em `iam-service/src/test/java/com/fabrica/iam/controller/AuthControllerTest.java`

### Implementation for User Story 3

- [ ] T025 [P] [US3] Criar `HealthResponse` e `HealthController` expondo `GET /api/v1/health` conforme `contracts/iam-openapi.yaml` em `iam-service/src/main/java/com/fabrica/iam/controller/HealthController.java`
- [ ] T026 [US3] Adicionar endpoint `GET /api/v1/auth/me` em `AuthController` retornando `InstrumentadorResponse` do usuário autenticado via `AuthService` em `iam-service/src/main/java/com/fabrica/iam/controller/AuthController.java`

**Checkpoint**: User Stories 1, 2 e 3 funcionais e testadas.

---

## Phase 6: User Story 4 - Publicação de Alterações de Instrumentadores para Demais Módulos (Priority: P3)

**Goal**: Publicar eventos assíncronos no tópico Kafka `iam.technician.events` (`TechnicianCreated`, `TechnicianUpdated`, `TechnicianDeactivated`) após commit transacional, seguindo o contrato `contracts/iam-technician-events.json` e sem nunca incluir senha/hash.

**Independent Test**: Executar `TechnicianEventPublisherTest` com `@EmbeddedKafka` disparando criação, atualização e inativação via `InstrumentadorService`/`MockMvc` e validando os eventos consumidos no tópico `iam.technician.events`.

### Tests for User Story 4 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T027 [P] [US4] Escrever testes de integração com `@EmbeddedKafka` verificando emissão de `TechnicianCreated`, `TechnicianUpdated` e `TechnicianDeactivated` no tópico `iam.technician.events` com envelope completo (`eventId`, `eventType`, `occurredAt`, `correlationId`, `schemaVersion=1.0`, `payload`) e ausência garantida de `senha`/`senhaHash` em `iam-service/src/test/java/com/fabrica/iam/messaging/TechnicianEventPublisherTest.java`

### Implementation for User Story 4

- [ ] T028 [P] [US4] Criar `TechnicianEventType`, `TechnicianEventPayload` (mapeando `Instrumentador.id`, `Instrumentador.nome`, `Instrumentador.matricula`, `Instrumentador.email`, `Instrumentador.telefone`, `Instrumentador.login`, `Instrumentador.role`, `Instrumentador.filialId`, `Instrumentador.ativo`, `Instrumentador.updatedAt` de `data-model.md`, excluindo `Instrumentador.senhaHash`) e `TechnicianEvent` conforme `contracts/iam-technician-events.json` em `iam-service/src/main/java/com/fabrica/iam/messaging/`
- [ ] T029 [P] [US4] Criar `KafkaProducerConfig` configurando `ProducerFactory` e `KafkaTemplate<String, TechnicianEvent>` com serialização JSON em `iam-service/src/main/java/com/fabrica/iam/config/KafkaProducerConfig.java`
- [ ] T030 [US4] Implementar `TechnicianEventPublisher` com `@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)` publicando em `iam.technician.events` com chave `payload.id`, e emitir eventos de domínio a partir de `InstrumentadorService` em `iam-service/src/main/java/com/fabrica/iam/messaging/TechnicianEventPublisher.java`

**Checkpoint**: Todas as User Stories (`US1`–`US4`) implementadas e verificadas de forma independente.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Limpeza de código legado substituído, verificação integrada do build multi-módulo, validação do `quickstart.md` e fechamento dos registros metodológicos do TCC.

- [ ] T031 Remover classes legadas substituídas (`Usuario.java`, `UsuarioRepository.java`, `UsuarioRepositoryTest.java`) garantindo zero referências órfãs em `iam-service/src/`
- [ ] T032 Executar `mvn -pl iam-service test` e `mvn test-compile` na raiz validando passagem de 100% dos testes de `iam-service` e compilação intacta de `equipment-service`
- [ ] T033 Validar sintaxe do `docker-compose.yml` (`docker compose config`) e revisar aderência completa aos cenários descritos em `specs/001-iam-instrumentadores/quickstart.md`
- [ ] T034 Atualizar registros da fase `implement` da Spec `001` no repositório do TCC (`tcc1/Documentos auxiliares/01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md` e `05-comparativo-antes-vs-sdd.md`)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Phase 1 (Setup)**: Sem dependências — iniciar primeiro.
- **Phase 2 (Foundational)**: Depende de Phase 1 — BLOQUEIA todas as User Stories.
- **Phase 3 (US1 - P1)**, **Phase 4 (US2 - P1)**, **Phase 5 (US3 - P2)**, **Phase 6 (US4 - P3)**: Todas dependem da conclusão da Phase 2 e podem ser executadas em ordem de prioridade (`US1 → US2 → US3 → US4`) ou em paralelo por desenvolvedores distintos (com atenção apenas a `AuthController.java`, tocado em `US2` e estendido em `US3`, e `InstrumentadorService.java`, criado em `US1` e conectado ao publisher em `US4`).
- **Phase 7 (Polish)**: Depende de todas as User Stories concluídas.

### Within Each User Story

1. Testes (`T013`–`T014`, `T018`–`T019`, `T023`–`T024`, `T027`) MUST ser escritos e executados no estado vermelho antes da implementação.
2. DTOs e modelos antes de Services.
3. Services antes de Controllers/Publishers.
4. Verificação com `mvn -pl iam-service test` ao fim de cada checkpoint.

### Parallel Opportunities

```bash
# Phase 1 — arquivos independentes:
T002 (docker-compose.yml) || T003 (infra/postgres/init-databases.sql) || T005 (application.yml dev/test)

# Phase 2 — módulos ortogonais:
T006 (Role.java) || T009 (GlobalExceptionHandler.java) || T010 (JwtService.java)

# Phase 3 (US1) — testes e DTOs em paralelo:
T013 (InstrumentadorRepositoryTest.java) || T014 (InstrumentadorControllerTest.java)
T015 (DTOs Instrumentador)

# Phase 6 (US4) — modelos de evento e configuração Kafka em paralelo:
T028 (TechnicianEvent/Payload/Type) || T029 (KafkaProducerConfig.java)
```

---

## Implementation Strategy

### MVP First (Phase 1 + Phase 2 + Phase 3 + Phase 4 — Escopo P1)
1. Completar Setup (POM multi-módulo + Docker Compose) e Foundational (Entidade, Repositório, RFC 7807, JWT Filter, Seed).
2. Entregar **US1** (CRUD completo de Instrumentadores) e **US2** (Auth/Refresh/RBAC) com TDD verde.
3. **Checkpoint MVP**: autenticar, cadastrar, filtrar, editar e inativar instrumentadores com segurança completa.

### Incremental Delivery (P2 + P3)
4. Entregar **US3** (`/health` e `/auth/me`) para integração imediata com o frontend.
5. Entregar **US4** (eventos Kafka `iam.technician.events`) preparando o consumo CQRS da Spec `003`.
6. Concluir **Phase 7** (limpeza, verificação multi-módulo e atualização das métricas no TCC).
