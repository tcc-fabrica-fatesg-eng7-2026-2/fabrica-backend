# Tasks: Cadastros de Filiais, Departamentos/Áreas, Terceirizadas e Instrumentos

**Input**: Design documents from `/specs/002-cadastros-equipamentos/`

**Prerequisites**: `plan.md` (required), `spec.md` (required), `research.md`, `data-model.md`, `contracts/equipment-openapi.yaml`, `contracts/equipment-events.json`, `quickstart.md`

**Tests**: MANDATORY per Constitution Principle IV (TDD — Red-Green-Refactor). Every User Story phase begins with automated tests written and verified failing before production code.

**Organization**: Tasks are grouped by phase and by User Story (`US1`–`US4`) to enable independent implementation and testing of each slice.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Maps task to its User Story (`[US1]`, `[US2]`, `[US3]`, `[US4]`)
- All paths are relative to the repository root (`fabrica-backend/`)

---

## Phase 1: Setup (Module Alignment & Configuration)

**Purpose**: Migrar `equipment-service` para o POM pai multi-módulo, adicionar segurança/validação/PostgreSQL/JWT e configurar perfis `dev` (PostgreSQL `equipment_db` + Kafka) e `test` (H2 `MODE=PostgreSQL` + EmbeddedKafka).

- [ ] T001 Atualizar `equipment-service/pom.xml` herdando o POM pai `com.fabrica:fabrica-backend` e adicionando `spring-boot-starter-security`, `spring-boot-starter-validation`, `jjwt-api`/`jjwt-impl`/`jjwt-jackson` (`0.11.5`), `org.postgresql:postgresql` (`runtime`), `com.h2database:h2` (`test`), `spring-security-test` (`test`) e `spring-boot-maven-plugin` em `equipment-service/pom.xml`
- [ ] T002 [P] Configurar datasource PostgreSQL (`equipment_db`), Kafka, JWT secret e flag `equipment.kafka.enabled=true` em `equipment-service/src/main/resources/application.yml` e perfil de testes H2 (`MODE=PostgreSQL`) + EmbeddedKafka (`equipment.kafka.enabled=false` padrão) em `equipment-service/src/test/resources/application.yml`

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Núcleo compartilhado de domínio (enums, entidades, repositórios), segurança JWT stateless + RBAC + multi-filial, tratamento de erros RFC 7807, utilitário de teste JWT e health check.

**⚠️ CRITICAL**: Nenhuma User Story deve iniciar antes da conclusão desta fase.

- [ ] T003 [P] Criar enums `ClassificacaoInstrumento` (`PCC`, `PPRO`, `NORMA`, `CONTROLE`) e `FrequenciaCalibracao` (`SEMESTRAL`, `ANUAL`, `PERSONALIZADA`) conforme `data-model.md` (`Instrumento.classificacao`, `Instrumento.frequencia`) em `equipment-service/src/main/java/com/fabrica/equipment/domain/`
- [ ] T004 [P] Criar exceções de domínio (`AccessScopeDeniedException`, `BusinessRuleViolationException`, `DuplicateResourceException`, `ResourceNotFoundException`) e `GlobalExceptionHandler` retornando `ProblemDetail` (`application/problem+json`, RFC 7807) para `400`, `403`, `404`, `409` e `422` com array `errors` em `equipment-service/src/main/java/com/fabrica/equipment/exception/GlobalExceptionHandler.java`
- [ ] T005 [P] Implementar `AuthenticatedActor`, `JwtTokenValidator` (validando assinatura HMAC-SHA256, expiração e `tokenType == ACCESS`), `JwtAuthenticationFilter` e `SecurityConfig` (liberando `/api/v1/health`, protegendo `/api/v1/**` com `401`/`403` em `application/problem+json`) em `equipment-service/src/main/java/com/fabrica/equipment/security/`
- [ ] T006 [P] Criar DTO genérico `PageResponse<T>` e `HealthResponse` + `HealthController` (`GET /api/v1/health`) conforme `contracts/equipment-openapi.yaml` em `equipment-service/src/main/java/com/fabrica/equipment/controller/HealthController.java`
- [ ] T007 [P] Criar infraestrutura base de eventos de domínio `EquipmentTopic`, `EquipmentEventType`, `EquipmentDomainEvent`, `KafkaProducerConfig` (configurando `JsonSerializer` sem type headers e os 4 tópicos `equipment.instrument.events`, `equipment.department.events`, `equipment.vendor.events`, `equipment.tenant.events`) e `EquipmentEventPublisher` (`@TransactionalEventListener(phase = AFTER_COMMIT, fallbackExecution = true)`) conforme `contracts/equipment-events.json` em `equipment-service/src/main/java/com/fabrica/equipment/messaging/` e `equipment-service/src/main/java/com/fabrica/equipment/config/KafkaProducerConfig.java`
- [ ] T008 Evoluir entidades JPA e repositórios com todas as restrições canônicas de `data-model.md`:
  - `Filial` (`Filial.id`, `Filial.nome`, `Filial.cnpj`, `Filial.endereco`, `Filial.ativo`, `Filial.createdAt`, `Filial.updatedAt`) em `equipment-service/src/main/java/com/fabrica/equipment/domain/Filial.java`
  - `Departamento` (`Departamento.id`, `Departamento.filialId`, `Departamento.nome`, `Departamento.codigo`, `Departamento.descricao`, `Departamento.ativo`, `Departamento.createdAt`, `Departamento.updatedAt`) em `equipment-service/src/main/java/com/fabrica/equipment/domain/Departamento.java`
  - `EmpresaTerceirizada` (`EmpresaTerceirizada.id`, `EmpresaTerceirizada.nome`, `EmpresaTerceirizada.cnpj`, `EmpresaTerceirizada.emailContato`, `EmpresaTerceirizada.telefoneContato`, `EmpresaTerceirizada.codigoExterno`, `EmpresaTerceirizada.ativo`, `EmpresaTerceirizada.createdAt`, `EmpresaTerceirizada.updatedAt`) em `equipment-service/src/main/java/com/fabrica/equipment/domain/EmpresaTerceirizada.java`
  - `Instrumento` (`Instrumento.id`, `Instrumento.filialId`, `Instrumento.departamentoId`, `Instrumento.terceirizadaPadraoId`, `Instrumento.tag`, `Instrumento.tagAnterior`, `Instrumento.corEtiqueta`, `Instrumento.nome`, `Instrumento.localizacao`, `Instrumento.equipamentoAssociado`, `Instrumento.descricao`, `Instrumento.rangeInicial`, `Instrumento.rangeFinal`, `Instrumento.faixaUsoInicial`, `Instrumento.faixaUsoFinal`, `Instrumento.unidadeMedida`, `Instrumento.classificacao`, `Instrumento.equipamentoCritico`, `Instrumento.frequencia`, `Instrumento.periodicidadeDias`, `Instrumento.numeroSap`, `Instrumento.numeroPlano`, `Instrumento.agendamentoAutomatico`, `Instrumento.ativo`, `Instrumento.createdAt`, `Instrumento.updatedAt`) em `equipment-service/src/main/java/com/fabrica/equipment/domain/Instrumento.java`
  - `ParametroMetadado` (`ParametroMetadado.chave`, `ParametroMetadado.descricao`, `ParametroMetadado.porFilial`, `ParametroMetadado.tipoValor`), `ParametroValor` (`ParametroValor.id`, `ParametroValor.parametro`, `ParametroValor.filialId`, `ParametroValor.valor`) e `ParametroListaValores` (`ParametroListaValores.id`, `ParametroListaValores.parametro`, `ParametroListaValores.valorPermitido`) + respectivos repositórios JPA (`FilialRepository`, `DepartamentoRepository`, `EmpresaTerceirizadaRepository`, `InstrumentoRepository`, `ParametroMetadadoRepository`, `ParametroValorRepository`, `ParametroListaValoresRepository`) em `equipment-service/src/main/java/com/fabrica/equipment/repository/`
- [ ] T009 [P] Criar helper de geração de JWT de teste `TestJwtFactory` (suportando `ADMINISTRADOR` global `"-1"`, `ADMINISTRADOR` local e `INSTRUMENTADOR` local) em `equipment-service/src/test/java/com/fabrica/equipment/support/TestJwtFactory.java`

**Checkpoint**: Fundação pronta — User Stories 1 a 4 podem ser testadas (RED) e implementadas (GREEN) de forma independente.

---

## Phase 3: User Story 1 - Cadastro e Gestão de Filiais e Departamentos/Áreas (Priority: P1) 🎯 MVP

**Goal**: Entregar CRUD completo com inativação lógica protegida de Filiais (`/api/v1/filiais`) e Departamentos/Áreas (`/api/v1/departamentos`), unicidade global de CNPJ e por filial de nome de departamento, RBAC e isolamento multi-filial.

**Independent Test**: Executar `HealthControllerTest`, `EquipmentRepositoryTest`, `FilialControllerTest` e `DepartamentoControllerTest` validando CRUD, CNPJ duplicado (`409`), nome de departamento duplicado na mesma filial (`409`) vs permitido em filial distinta (`201`), isolamento multi-filial (`403`) e bloqueio de inativação com vínculos ativos (`409`).

### Tests for User Story 1 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T010 [P] [US1] Escrever testes de repositório cobrindo normalização de `Filial.cnpj`, unicidade por filial de `Departamento.nome` e `Instrumento.tag`, e seed de parâmetros em `equipment-service/src/test/java/com/fabrica/equipment/repository/EquipmentRepositoryTest.java`
- [ ] T011 [P] [US1] Escrever testes `MockMvc` para `GET /api/v1/health` (público, < 1s) em `equipment-service/src/test/java/com/fabrica/equipment/controller/HealthControllerTest.java`
- [ ] T012 [P] [US1] Escrever testes `MockMvc` para `/api/v1/filiais` (CRUD admin global, CNPJ formatado/duplicado `409`, validação `422`, bloqueio RBAC `403` para local/instrumentador, bloqueio de inativação com departamento ou instrumento ativo `409`) em `equipment-service/src/test/java/com/fabrica/equipment/controller/FilialControllerTest.java`
- [ ] T013 [P] [US1] Escrever testes `MockMvc` para `/api/v1/departamentos` (CRUD por filial, unicidade case-insensitive na filial `409`, mesmo nome permitido em outra filial `201`, isolamento multi-filial `403`, bloqueio de inativação com instrumento ativo `409`) em `equipment-service/src/test/java/com/fabrica/equipment/controller/DepartamentoControllerTest.java`

### Implementation for User Story 1

- [ ] T014 [P] [US1] Criar DTOs `CreateFilialRequest`, `UpdateFilialRequest`, `FilialResponse`, `CreateDepartamentoRequest`, `UpdateDepartamentoRequest` e `DepartamentoResponse` alinhados a `contracts/equipment-openapi.yaml` e às restrições de `data-model.md` (`Filial.nome`, `Filial.cnpj`, `Filial.endereco`, `Filial.ativo`, `Departamento.filialId`, `Departamento.nome`, `Departamento.codigo`, `Departamento.descricao`, `Departamento.ativo`) em `equipment-service/src/main/java/com/fabrica/equipment/dto/`
- [ ] T015 [US1] Implementar `FilialService` (normalização/validação de `Filial.cnpj` 14 dígitos, unicidade global, inativação bloqueada se houver departamentos ou instrumentos ativos, emissão de `TenantCreated`/`TenantUpdated`/`TenantDeactivated`) e `FilialController` em `equipment-service/src/main/java/com/fabrica/equipment/service/FilialService.java` e `equipment-service/src/main/java/com/fabrica/equipment/controller/FilialController.java`
- [ ] T016 [US1] Implementar `DepartamentoService` (validação de `Filial` ativa, unicidade case-insensitive de `Departamento.nome` por `Departamento.filialId`, RBAC/multi-filial, inativação bloqueada se houver instrumentos ativos, emissão de `DepartmentCreated`/`DepartmentUpdated`/`DepartmentDeactivated`) e `DepartamentoController` em `equipment-service/src/main/java/com/fabrica/equipment/service/DepartamentoService.java` e `equipment-service/src/main/java/com/fabrica/equipment/controller/DepartamentoController.java`

**Checkpoint**: User Story 1 (Filiais e Departamentos/Áreas) funcional e testada de forma independente.

---

## Phase 4: User Story 3 - Cadastro e Gestão de Empresas Terceirizadas (Priority: P2)

**Goal**: Entregar CRUD completo de Empresas Terceirizadas (`/api/v1/terceirizadas`) com normalização/unicidade de CNPJ, metadados de contato/integração externa e bloqueio de inativação com instrumentos ativos vinculados.

**Independent Test**: Executar `TerceirizadaControllerTest` cobrindo cadastro, filtros paginados, atualização, conflito de CNPJ `409`, RBAC `403` e bloqueio de inativação com instrumento ativo `409`.

### Tests for User Story 3 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T017 [P] [US3] Escrever testes `MockMvc` para `/api/v1/terceirizadas` (CRUD admin, consulta por instrumentador, normalização/duplicidade de CNPJ `409`, validação `422`, bloqueio de inativação com instrumento ativo `409`) em `equipment-service/src/test/java/com/fabrica/equipment/controller/TerceirizadaControllerTest.java`

### Implementation for User Story 3

- [ ] T018 [P] [US3] Criar DTOs `CreateTerceirizadaRequest`, `UpdateTerceirizadaRequest` e `TerceirizadaResponse` alinhados a `contracts/equipment-openapi.yaml` e `data-model.md` (`EmpresaTerceirizada.nome`, `EmpresaTerceirizada.cnpj`, `EmpresaTerceirizada.emailContato`, `EmpresaTerceirizada.telefoneContato`, `EmpresaTerceirizada.codigoExterno`, `EmpresaTerceirizada.ativo`) em `equipment-service/src/main/java/com/fabrica/equipment/dto/`
- [ ] T019 [US3] Implementar `TerceirizadaService` (normalização/unicidade de `EmpresaTerceirizada.cnpj`, bloqueio de inativação se vinculada a instrumentos ativos, emissão de `VendorCreated`/`VendorUpdated`/`VendorDeactivated`) e `TerceirizadaController` em `equipment-service/src/main/java/com/fabrica/equipment/service/TerceirizadaService.java` e `equipment-service/src/main/java/com/fabrica/equipment/controller/TerceirizadaController.java`

**Checkpoint**: Empresas Terceirizadas prontas para vinculação nos Instrumentos.

---

## Phase 5: User Story 2 - Cadastro e Gestão de Instrumentos de Medição (Priority: P1) 🎯 MVP

**Goal**: Entregar CRUD completo e filtros avançados de Instrumentos (`/api/v1/instrumentos`) cobrindo todos os campos da planilha `AN-NR-MAN-1001`, derivação automática de `periodicidadeDias`, validação de intervalos range/faixa de uso, integridade referencial de departamento/terceirizada, RBAC (instrumentador pode criar/atualizar na própria filial; somente admin inativa) e eventos para **todos** os instrumentos.

**Independent Test**: Executar `InstrumentoControllerTest` validando cadastro completo (semestral 180d, anual 365d, personalizada), filtros combinados, atualização, inativação lógica, intervalos invertidos `422`, departamento de outra filial `422`/`403`, TAG duplicada na mesma filial `409` vs permitida em outra filial `201`, e permissões RBAC.

### Tests for User Story 2 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T020 [P] [US2] Escrever testes `MockMvc` para `/api/v1/instrumentos` cobrindo cadastro completo (`AN-NR-MAN-1001`), derivação automática de `periodicidadeDias` (`SEMESTRAL=180`, `ANUAL=365`, `PERSONALIZADA` obrigatória), filtros combinados (`filialId`, `departamentoId`, `terceirizadaPadraoId`, `classificacao`, `equipamentoCritico`, `frequencia`, `agendamentoAutomatico`, `ativo`, `q`), atualização, inativação lógica (`204` só admin; `403` para instrumentador), permissão de criação/edição pelo `INSTRUMENTADOR` na própria filial, intervalos invertidos `422`, departamento inativo ou de outra filial `422`, terceirizada inativa `422`, TAG duplicada na mesma filial `409` vs permitida em outra filial `201` em `equipment-service/src/test/java/com/fabrica/equipment/controller/InstrumentoControllerTest.java`

### Implementation for User Story 2

- [ ] T021 [P] [US2] Criar DTOs `CreateInstrumentoRequest`, `UpdateInstrumentoRequest` e `InstrumentoResponse` alinhados a `contracts/equipment-openapi.yaml` e `data-model.md` (`Instrumento.filialId`, `Instrumento.departamentoId`, `Instrumento.terceirizadaPadraoId`, `Instrumento.tag`, `Instrumento.tagAnterior`, `Instrumento.corEtiqueta`, `Instrumento.nome`, `Instrumento.localizacao`, `Instrumento.equipamentoAssociado`, `Instrumento.descricao`, `Instrumento.rangeInicial`, `Instrumento.rangeFinal`, `Instrumento.faixaUsoInicial`, `Instrumento.faixaUsoFinal`, `Instrumento.unidadeMedida`, `Instrumento.classificacao`, `Instrumento.equipamentoCritico`, `Instrumento.frequencia`, `Instrumento.periodicidadeDias`, `Instrumento.numeroSap`, `Instrumento.numeroPlano`, `Instrumento.agendamentoAutomatico`, `Instrumento.ativo`) em `equipment-service/src/main/java/com/fabrica/equipment/dto/`
- [ ] T022 [US2] Refatorar `InstrumentoService` (derivação de `Instrumento.periodicidadeDias`, validação de intervalos `rangeInicial <= rangeFinal` e `faixaUsoInicial <= faixaUsoFinal`, validação de `Filial`/`Departamento` ativo na mesma filial e `EmpresaTerceirizada` ativa, unicidade de `Instrumento.tag` por filial, paginação/filtros via `Specification`, RBAC/multi-filial, inativação lógica e publicação de `InstrumentCreated`/`InstrumentUpdated`/`InstrumentDeactivated` para TODOS os instrumentos — automáticos e manuais) e `InstrumentoController` em `equipment-service/src/main/java/com/fabrica/equipment/service/InstrumentoService.java` e `equipment-service/src/main/java/com/fabrica/equipment/controller/InstrumentoController.java`

**Checkpoint**: Núcleo de cadastros industriais (Filiais, Departamentos, Terceirizadas, Instrumentos) 100% funcional e testado.

---

## Phase 6: User Story 4 - Parâmetros Operacionais e Eventos CQRS Kafka (Priority: P2)

**Goal**: Entregar seed e API de Parâmetros Operacionais (`/api/v1/parametros`) com precedência filial → global e validação de `TipoValor`, e validar integralmente via `@EmbeddedKafka` a publicação pós-commit nos 4 tópicos `equipment.*.events`.

**Independent Test**: Executar `ParametroControllerTest` (precedência filial → global, validação `NUMERO`/`LISTA`/`BOOLEAN`, RBAC) e `EquipmentEventPublisherTest` (`@EmbeddedKafka` nos 4 tópicos validando envelope completo e publicação tanto para instrumento automático quanto manual).

### Tests for User Story 4 (TDD — Write FIRST and confirm FAIL) ⚠️

- [ ] T023 [P] [US4] Escrever testes `MockMvc` para `/api/v1/parametros` e `PUT /api/v1/parametros/{chave}` cobrindo seed padrão (`DIAS_ANTECEDENCIA_AVISO=30`, `TIPO_CERTIFICADO_PADRAO=Rastreado`), sobrescrita por filial com precedência sobre global, validação de tipo/lista (`422`) e restrição RBAC (`403` para instrumentador e admin local tentando editar global `"-1"`) em `equipment-service/src/test/java/com/fabrica/equipment/controller/ParametroControllerTest.java`
- [ ] T024 [P] [US4] Escrever testes de integração `@EmbeddedKafka` verificando publicação nos 4 tópicos (`equipment.tenant.events`, `equipment.department.events`, `equipment.vendor.events`, `equipment.instrument.events`) incluindo instrumento **manual** (`agendamentoAutomatico=false`) e **automático** (`agendamentoAutomatico=true`), criação/atualização/inativação e conformidade ao schema `contracts/equipment-events.json` em `equipment-service/src/test/java/com/fabrica/equipment/messaging/EquipmentEventPublisherTest.java`

### Implementation for User Story 4

- [ ] T025 [P] [US4] Criar DTOs `ParametroResolvedResponse` e `UpsertParametroValorRequest` + `ParametroSeeder` (inicializando `DIAS_ANTECEDENCIA_AVISO` e `TIPO_CERTIFICADO_PADRAO` conforme `data-model.md`: `ParametroMetadado.chave`, `ParametroMetadado.descricao`, `ParametroMetadado.porFilial`, `ParametroMetadado.tipoValor`, `ParametroValor.filialId`, `ParametroValor.valor`, `ParametroListaValores.valorPermitido`) em `equipment-service/src/main/java/com/fabrica/equipment/config/ParametroSeeder.java` e `equipment-service/src/main/java/com/fabrica/equipment/dto/`
- [ ] T026 [US4] Implementar `ParametroService` (resolução com precedência filial → global `"-1"`, validação de `TipoValor` e `ParametroListaValores`, RBAC/multi-filial) e `ParametroController` em `equipment-service/src/main/java/com/fabrica/equipment/service/ParametroService.java` e `equipment-service/src/main/java/com/fabrica/equipment/controller/ParametroController.java`

**Checkpoint**: Todas as User Stories (`US1`–`US4`) implementadas e verificadas.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Limpeza de classes legadas substituídas, validação da suíte completa do monorepo (`iam-service` + `equipment-service`), validação do `quickstart.md` e registro das métricas da Spec `002` no TCC.

- [ ] T027 Remover classes legadas substituídas (`Criticidade.java`, `DomainBaseTest.java`, `InstrumentoTest.java`, `ParametrosTest.java`, `InstrumentoServiceKafkaTest.java`) garantindo zero referências órfãs em `equipment-service/src/`
- [ ] T028 Executar suíte completa do monorepo `mvn test -B` validando 100% de passagem em `iam-service` e `equipment-service`
- [ ] T029 Revisar conformidade com `specs/002-cadastros-equipamentos/quickstart.md` e atualizar os registros da Spec `002` em `tcc1/Documentos auxiliares/` (`01-diario-de-bordo-sdd.md`, `04-metricas-consumo-e-qualidade.md` e `05-comparativo-antes-vs-sdd.md`)

---

## Dependencies & Execution Order

- **Phase 1 (Setup)** → **Phase 2 (Foundational)** → **Phase 3 (US1: Filiais/Departamentos)** + **Phase 4 (US3: Terceirizadas)** → **Phase 5 (US2: Instrumentos)** → **Phase 6 (US4: Parâmetros + Eventos CQRS)** → **Phase 7 (Polish & TCC)**.
- *Nota de ordenação*: `US3` (Terceirizadas) foi posicionada logo antes de `US2` (Instrumentos) para permitir testar `terceirizadaPadraoId` de ponta a ponta via API sem stubs; ambos permanecem independentemente testáveis.
- Dentro de cada User Story: Testes (`RED`) → DTOs → Services/Controllers → Verificação (`GREEN`).
