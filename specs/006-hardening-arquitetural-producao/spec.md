# Feature Specification: Hardening Arquitetural, Confiabilidade e Prontidão para Produção

**Feature Branch**: `006-hardening-arquitetural-producao`

**Created**: 2026-11-30

**Status**: Draft

**Input**: User description: "Seguindo a metodologia SDD corrija os pontos criticados na revisão sênior do backend e documente todas as decisões."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Uniformidade de Contratos REST (`PageResponse` e RFC 7807 `500`) (Priority: P0)

Consumidores das APIs (frontend web e clientes integradores) precisam receber exatamente o mesmo envelope de paginação `{data, meta}` em todos os quatro microserviços — incluindo o `integration-service` — e respostas de erro estritamente em `application/problem+json` (RFC 7807) inclusive em falhas internas inesperadas (`HTTP 500`), nunca vazando stack traces nem detalhes internos sensíveis.

**Why this priority**: Elimina divergências de contrato entre microserviços que obrigariam lógica condicional no frontend e fecha a única brecha de conformidade com o Princípio III da Constitution.

**Independent Test**: Consultar `/api/v1/integracoes/status` e `/api/v1/integracoes/logs` verificando `$.data` e `$.meta.{page,size,totalElements,totalPages}`, e disparar uma exceção inesperada em um controller/service verificando retorno `500` com `Content-Type: application/problem+json`, campos `type`, `title`, `status`, `detail` sanitizado e registro de `log.error`.

**Acceptance Scenarios**:

1. **Given** qualquer endpoint paginado nos 4 microserviços (`iam`, `equipment`, `scheduling`, `integration`), **When** o cliente solicita uma página, **Then** a resposta retorna o envelope padronizado `{"data": [...], "meta": {"page": ..., "size": ..., "totalElements": ..., "totalPages": ...}}`.
2. **Given** uma exceção runtime não prevista durante o atendimento de qualquer requisição REST, **When** o `GlobalExceptionHandler` intercepta o erro, **Then** retorna `HTTP 500` em `application/problem+json` sem stack trace nem segredos e registra `log.error` correlacionado ao `traceId`.

---

### User Story 2 - Migrações Versionadas (Flyway) e Eliminação de Queries `N+1` (Priority: P0)

A evolução de banco de dados dos quatro microserviços precisa ser auditável e segura via scripts versionados (Flyway) — incluindo restrição única parcial para impedir agendamentos duplicados em concorrência — e as listagens principais (especialmente o Painel de Vencimentos sobre 1.200+ instrumentos) precisam paginar no banco de dados e carregar associações em lote sem explosão `N+1`.

**Why this priority**: `ddl-auto: update` não é seguro em produção, e paginação em memória com `2N` queries degrada severamente a latência com o volume real da planilha `AN-NR-MAN-1001` (1.223 instrumentos).

**Independent Test**: Executar testes de paginação do `PainelVencimentoService` (filtrando `NO_PRAZO`, `CALIBRAR`, `ATRASADO`, `SEM_CRONOGRAMA`), `InstrumentoService`, `AgendamentoService` e `CertificadoService` validando carregamento em lote sem `N+1` e conferindo que todos os 4 microserviços possuem scripts Flyway `V1__init.sql` válidos e `application-prod.yml` com `ddl-auto: validate`.

**Acceptance Scenarios**:

1. **Given** os quatro bancos isolados (`iam_db`, `equipment_db`, `scheduling_db`, `integration_db`), **When** cada microserviço inicia em modo de produção, **Then** o Flyway aplica/valida as migrações `V1__init.sql` (incluindo tabela de outbox, tabela de lock distribuído e índice único parcial de agendamento aberto) com Hibernate em `ddl-auto: validate`.
2. **Given** centenas de instrumentos no `scheduling-service`, **When** um usuário consulta `/api/v1/painel/vencimentos` com filtro `situacaoPrazo`, **Then** a filtragem e paginação ocorrem diretamente na consulta SQL e os nomes de terceirizadas e flags de agendamento aberto são resolvidos em lote (quantidade constante de queries por página).

---

### User Story 3 - Confiabilidade de Mensageria Kafka (Outbox, Callback Verificado, ErrorHandler/DLT e Ordem CQRS) (Priority: P0)

Eventos críticos da Saga (`BookExternalCalibrationCommand`, `BookingSucceeded`, `BookingFailed`, `CertificateCollected`, `CalibrationConcluded`) não podem ser perdidos silenciosamente em caso de indisponibilidade momentânea do broker Kafka ou do PostgreSQL; falhas em consumidores devem acionar retentativas controladas com encaminhamento automático para Dead-Letter Topic (`*.DLT`), e eventos CQRS atrasados fora de ordem não podem sobrescrever snapshots mais recentes.

**Why this priority**: Resolve os dois maiores riscos de confiabilidade distribuída identificados na revisão sênior (*dual-write* silencioso na publicação e *commit* de offset após exceção engolida no consumo).

**Independent Test**: Testar: (1) gravação transacional na tabela `outbox_events` e despacho/retentativa confiável no `scheduling-service` e `integration-service`, (2) tratamento de erro nos publishers (`whenComplete` + métrica `fabrica.kafka.publish.errors`), (3) `DefaultErrorHandler` com `FixedBackOff` + `DeadLetterPublishingRecoverer` encaminhando poison pills para `.DLT`, e (4) descarte idempotente de evento `InstrumentUpdated` com `updatedAt` mais antigo que o snapshot já persistido.

**Acceptance Scenarios**:

1. **Given** um comando/evento da Saga salvo na mesma transação do negócio (`outbox_events`), **When** o envio ao Kafka conclui com sucesso, **Then** o registro outbox é marcado como `PUBLISHED`; **When** o broker falha temporariamente, **Then** permanece `PENDING` com `attempts` incrementado e erro registrado para reenvio automático pelo relay.
2. **Given** uma mensagem malformada ou erro persistente durante o consumo Kafka em `scheduling-service` ou `integration-service`, **When** o consumidor lança exceção, **Then** o `DefaultErrorHandler` realiza retentativas configuradas e, esgotadas as tentativas, publica a mensagem no Dead-Letter Topic (`<topic>.DLT`) sem engolir o erro silenciosamente.
3. **Given** um snapshot de instrumento já atualizado com timestamp `T2`, **When** chega um evento `InstrumentUpdated` atrasado com timestamp `T1 < T2`, **Then** o `SnapshotSyncService` preserva os dados mais recentes de `T2` e registra o evento como processado.

---

### User Story 4 - Segurança de Produção, CORS, RBAC Operacional e Lock Distribuído (ShedLock) (Priority: P1)

Em ambiente de produção, os serviços devem recusar inicialização se segredos críticos (`JWT_SECRET`, `DB_PASSWORD`, senha admin inicial) não forem fornecidos, suportar CORS configurável para o frontend, restringir endpoints de operação global (`/monitoramento/executar` e `/integracoes/sincronizar`) a administradores, reduzir o TTL do access token em produção para `15 minutos` e coordenar os jobs `@Scheduled` via lock distribuído (ShedLock) para suportar múltiplas réplicas com segurança.

**Why this priority**: Elimina vulnerabilidades de configuração padrão em produção, viabiliza integração direta com frontend web e permite escalar horizontalmente (`replicas > 1`) sem duplicidade de agendamentos ou pollings.

**Acceptance Scenarios**:

1. **Given** um usuário com perfil `INSTRUMENTADOR` (não administrador), **When** tenta acionar `POST /api/v1/monitoramento/executar` ou `POST /api/v1/integracoes/sincronizar`, **Then** o sistema retorna `403 Forbidden` em RFC 7807.
2. **Given** uma requisição *preflight* `OPTIONS` de uma origem permitida em `app.cors.allowed-origins`, **When** atinge qualquer dos 4 microserviços, **Then** os cabeçalhos CORS corretos são retornados.
3. **Given** o perfil `prod` (`application-prod.yml`), **When** inspecionado, **Then** não possui valores default para `JWT_SECRET` nem `DB_PASSWORD`, define `ddl-auto: validate`, habilita Flyway e configura `jwt.expiration` para `900000` ms (`15 min`).
4. **Given** os métodos agendados de `VencimentoMonitorService` e `CertificatePollingService`, **When** executam em cluster com múltiplas instâncias, **Then** são protegidos por `@SchedulerLock` apoiado em PostgreSQL (`shedlock`).

---

### User Story 5 - Modularidade Técnica Comum, Dockerfiles Multi-Stage e CI GitHub Actions (Priority: P2)

A infraestrutura transversal duplicada nos quatro serviços (`PageResponse`, `AuthenticatedActor`, `JwtTokenValidator`, `ProblemDetailFactory`, `SensitiveDataMaskingConverter`) deve ser consolidada em um módulo técnico puro (`fabrica-platform-common`, sem nenhuma entidade/regra de domínio), acompanhada de `Dockerfile` multi-stage seguro (non-root) para cada microserviço e pipeline de CI no GitHub Actions validando `mvn test` e os Docker Composes em todo PR.

**Why this priority**: Reduz duplicação (~1.000+ linhas repetidas), impede novas divergências de contrato entre serviços e automatiza os quality gates da Constitution no GitHub.

**Independent Test**: Validar compilação e testes do novo módulo `fabrica-platform-common` + os 4 microserviços consumindo suas classes transversais, validar sintaxe dos 4 `Dockerfile` e do workflow `.github/workflows/ci.yml`.

**Acceptance Scenarios**:

1. **Given** o módulo `fabrica-platform-common` no POM pai, **When** `mvn test -B` é executado no monorepo, **Then** todos os 4 serviços compilam e reutilizam `PageResponse`, `SensitiveDataMaskingConverter`, `ProblemDetailFactory` e utilitários JWT/actor compartilhados sem duplicar código nem compartilhar domínio.
2. **Given** os 4 `Dockerfile` multi-stage e `.github/workflows/ci.yml`, **When** validados, **Then** cada imagem usa JRE 21 slim com usuário não-root e o CI executa `mvn test -B` + validação dos 3 Docker Composes.

---

### Edge Cases

- **Testes com H2 e Flyway:** As migrações Flyway utilizam dialeto PostgreSQL (incluindo índice único parcial); nos testes unitários/integração H2, o Flyway permanece desabilitado (`spring.flyway.enabled=false`) com H2 `create-drop`, enquanto testes dedicados validam sintaxe/presença de todos os scripts `V1__init.sql` e configurações `application-prod.yml`.
- **ShedLock em testes:** A tabela `shedlock` e o `LockProvider` JDBC funcionam nativamente em H2 nos testes (ou `shedlock` desabilitado/habilitado de forma transparente sem quebrar chamadas diretas aos serviços).
- **Outbox durante testes com Kafka desabilitado (`*.kafka.enabled=false`):** Eventos continuam gravados na tabela `outbox_events` (comprovando atomicidade), e o envio efetivo ao broker só dispara quando `*.kafka.enabled=true` (como nos testes `@EmbeddedKafka`).
- **Compatibilidade do `iam-service` com `InstrumentadorPageResponse`:** O `iam-service` já retorna `{data, meta}` — migrar para `PageResponse<InstrumentadorResponse>` do módulo comum mantém 100% da estrutura JSON sem quebra.
- **Poison pill no Kafka (`DefaultErrorHandler`):** Se um consumidor receber JSON inválido ou payload corrompido, após as retentativas configuradas, a mensagem vai para `<topic>.DLT` sem travar a partição nem perder rastreabilidade.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Todos os 4 microserviços MUST retornar o mesmo contrato de paginação `{"data": [...], "meta": {"page", "size", "totalElements", "totalPages"}}` (atualizando `integration-service` e seu contrato OpenAPI).
- **FR-002**: Todos os 4 `GlobalExceptionHandler` MUST possuir handler `@ExceptionHandler(Exception.class)` retornando `HTTP 500` em `application/problem+json` (RFC 7807) sanitizado e registrando `log.error(...)`.
- **FR-003**: Todos os 4 microserviços MUST incluir **Flyway** com script `db/migration/V1__init.sql` correspondente ao seu schema isolado, incluindo tabela `outbox_events` (`scheduling` e `integration`), tabela `shedlock` (`scheduling` e `integration`) e índice único parcial `uq_agendamento_aberto_instrumento` em `scheduling_db`.
- **FR-004**: `PainelVencimentoService.list` MUST empurrar a filtragem de `situacaoPrazo` e paginação diretamente para o banco de dados via `Specification` + `Pageable`, carregando nomes de terceirizadas e flags de agendamento aberto em lote (`findAllById`/`IN`), eliminando a paginação em memória e as `2N` queries.
- **FR-005**: `InstrumentoService.list`, `AgendamentoService.list` e `CertificadoService.list` MUST resolver nomes/TAGs referenciados em lote por página (`findAllById`), eliminando queries `N+1`.
- **FR-006**: `scheduling-service` e `integration-service` MUST implementar **Transactional Outbox** (`OutboxEvent` persistido na mesma transação JPA + tentativa de despacho pós-commit + relay `@Scheduled` para reenvio de pendentes em caso de indisponibilidade do broker), além de callback `.whenComplete(...)` com `log.error` e métrica `fabrica.kafka.publish.errors` nos 4 publishers.
- **FR-007**: Os consumidores Kafka de `scheduling-service` e `integration-service` MUST utilizar `DefaultErrorHandler` com backoff configurável e `DeadLetterPublishingRecoverer` (encaminhando falhas esgotadas para `<topic>.DLT`) em vez de engolir exceções com `try/catch`.
- **FR-008**: `SnapshotSyncService` MUST ignorar atualizações CQRS cujo `payload.updatedAt` seja anterior ao `updatedAt` já persistido no snapshot, prevenindo sobrescrita por eventos fora de ordem.
- **FR-009**: Todos os 4 microserviços MUST fornecer `application-prod.yml` exigindo variáveis de ambiente obrigatórias sem fallback inseguro (`JWT_SECRET`, `DB_PASSWORD`, e `IAM_SEED_ADMIN_PASSWORD` no IAM), `ddl-auto: validate`, `spring.flyway.enabled: true` e `jwt.expiration: 900000` (`15 min`) no `iam-service`.
- **FR-010**: Todos os 4 `SecurityConfig` MUST configurar **CORS** parametrizável via propriedade `app.cors.allowed-origins`.
- **FR-011**: Os endpoints operacionais globais `POST /api/v1/monitoramento/executar` e `POST /api/v1/integracoes/sincronizar` MUST exigir perfil `ADMINISTRADOR` (`403 Forbidden` em RFC 7807 para `INSTRUMENTADOR`).
- **FR-012**: Os jobs `@Scheduled` de `VencimentoMonitorService`, `CertificatePollingService` e dos relays de Outbox MUST ser protegidos por **ShedLock** (`@SchedulerLock`) sobre JDBC/PostgreSQL.
- **FR-013**: A infraestrutura técnica transversal sem domínio (`PageResponse`, `AuthenticatedActor`, `JwtTokenValidator`, `ProblemDetailFactory`, `SensitiveDataMaskingConverter`) MUST ser extraída para o módulo técnico `fabrica-platform-common` e reutilizada pelos microserviços.
- **FR-014**: Cada um dos 4 microserviços MUST possuir um `Dockerfile` multi-stage (Maven build + Eclipse Temurin JRE 21 slim, rodando sob usuário non-root).
- **FR-015**: O repositório `fabrica-backend` MUST possuir pipeline GitHub Actions (`.github/workflows/ci.yml`) executando `mvn test -B` e validação `docker compose config -q` (`dev` e `prod`).
- **FR-016**: Todos os ajustes e decisões arquiteturais MUST ser registrados em `ADR-006` e atualizados em `tcc1/Documentos auxiliares/`.

### Key Entities / Artifacts

- **OutboxEvent (`outbox_events`)**: Registro transacional de mensageria (`id`, `topic`, `messageKey`, `eventType`, `payloadJson`, `status` [`PENDING`/`PUBLISHED`/`FAILED`], `attempts`, `lastError`, `createdAt`, `publishedAt`).
- **ShedLock (`shedlock`)**: Tabela padrão de coordenação distribuída (`name`, `lock_until`, `locked_at`, `locked_by`).
- **Fabrica Platform Common (`fabrica-platform-common`)**: Módulo Maven estritamente técnico (sem `@Entity` nem regras de negócio) contendo `PageResponse<T>`, `AuthenticatedActor`, `JwtTokenValidator`, `ProblemDetailFactory` e `SensitiveDataMaskingConverter`.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos endpoints paginados nos 4 microserviços retornam `{"data": [...], "meta": {...}}` e 100% das exceções não tratadas retornam `HTTP 500` em `application/problem+json`.
- **SC-002**: 100% dos 4 microserviços possuem scripts Flyway `V1__init.sql`, `application-prod.yml` fail-fast e `Dockerfile` multi-stage non-root.
- **SC-003**: `PainelVencimentoService`, `InstrumentoService`, `AgendamentoService` e `CertificadoService` executam listagem paginada sem queries `N+1` por item (carregamento em lote via `findAllById`/`IN`).
- **SC-004**: Eventos da Saga gravam `OutboxEvent` atomicamente; consumidores Kafka encaminham falhas definitivas para `.DLT` via `DefaultErrorHandler`; eventos CQRS fora de ordem (`updatedAt` antigo) não sobrescrevem snapshots mais novos.
- **SC-005**: Endpoints operacionais globais bloqueiam `INSTRUMENTADOR` com `403`, CORS responde a preflight `OPTIONS` e `@SchedulerLock` protege todos os schedulers distribuídos.
- **SC-006**: 100% da suíte do monorepo (`mvn test -B` em `fabrica-platform-common` + 4 microserviços) passa sem falhas ou skips.
