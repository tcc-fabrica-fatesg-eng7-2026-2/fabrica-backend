# Research & Technical Decisions: 006-hardening-arquitetural-producao

**Date**: 2026-11-30  
**Feature**: `specs/006-hardening-arquitetural-producao/spec.md`  
**Constitution**: `.specify/memory/constitution.md` (v1.0.0)

---

## 1. Módulo Técnico Comum (`fabrica-platform-common`) vs. Isolamento de Domínio (Princípio II)

- **Decision**: Criar o módulo Maven `fabrica-platform-common` contendo **estritamente primitivas técnicas sem domínio** (`PageResponse<T>`, `AuthenticatedActor`, `JwtTokenValidator`, `ProblemDetailFactory`, `SensitiveDataMaskingConverter`). Nenhuma `@Entity`, nenhum DTO de negócio e nenhum contrato de evento Kafka entra nesse módulo.
- **Rationale**:
  - Elimina ~1.000 linhas de duplicação transversal e impede definitivamente divergências como o `PageResponse` (`content` vs `{data, meta}`) no `integration-service`.
  - Preserva 100% do Princípio II da Constitution (Database-per-Service e zero acoplamento de domínio entre os 4 microserviços).
- **Nota sobre `iam-service`:** `iam-service` tem sua própria lógica de `JwtAuthenticationFilter` (consulta `InstrumentadorRepository` para revogação imediata de usuário inativo) e seu `AuthenticatedActor` usa `UUID`/`Role`, mas pode reutilizar `PageResponse<T>`, `ProblemDetailFactory` e `SensitiveDataMaskingConverter`; já `equipment-service`, `scheduling-service` e `integration-service` compartilham integralmente `AuthenticatedActor`, `JwtTokenValidator`, `PageResponse<T>`, `ProblemDetailFactory` e `SensitiveDataMaskingConverter`!

---

## 2. Migrações Versionadas com Flyway + Índice Único Parcial

- **Decision**: Adicionar `org.flywaydb:flyway-core` (gerenciado pelo Spring Boot `3.2.0` -> Flyway `9.22.3`, compatível com PostgreSQL 16 sem artefato extra) nos 4 microserviços, com `src/main/resources/db/migration/V1__init.sql` em cada serviço.
  - Em `application.yml` (dev): `spring.flyway.enabled: ${FLYWAY_ENABLED:true}` e `hibernate.ddl-auto: ${JPA_DDL_AUTO:validate}` (em dev com PostgreSQL limpo o Flyway cria tudo e o Hibernate valida!).
  - Em `application-prod.yml`: `spring.flyway.enabled: true` e `hibernate.ddl-auto: validate` (estrito, sem override perigoso).
  - Em `src/test/resources/application.yml` (H2): `spring.flyway.enabled: false` e `hibernate.ddl-auto: create-drop` (mantendo execução rápida e independente de dialeto PostgreSQL nos testes, com teste automatizado validando a estrutura dos 4 `V1__init.sql`).
  - Em `scheduling-service/src/main/resources/db/migration/V1__init.sql`, incluir o índice único parcial PostgreSQL:
    `CREATE UNIQUE INDEX uq_agendamento_aberto_instrumento ON agendamentos_calibracao (instrumento_id) WHERE status NOT IN ('CONCLUIDO', 'CANCELADO');`

---

## 3. Eliminação de `N+1` e Paginação SQL Real no `PainelVencimentoService`

- **Decision**:
  - Em `PainelVencimentoService.list`: converter `SituacaoPrazo` diretamente em predicados JPA `Specification`:
    - `SEM_CRONOGRAMA`: `cb.isNull(root.get("dataProximaCalibracao"))`
    - `ATRASADO`: `cb.lessThan(root.get("dataProximaCalibracao"), today)`
    - `CALIBRAR`: `cb.between(root.get("dataProximaCalibracao"), today, today.plusDays(diasAntecedencia))`
    - `NO_PRAZO`: `cb.greaterThan(root.get("dataProximaCalibracao"), today.plusDays(diasAntecedencia))`
  - Executar `instrumentoRepository.findAll(spec, PageRequest.of(safePage, safeSize, Sort.by("tag")))` paginando diretamente no banco.
  - Para os itens da página retornada (no máximo `size` itens), executar **2 consultas em lote** no total:
    1. `terceirizadaRepository.findAllById(vendorIds)` → `Map<UUID, String>`
    2. `agendamentoRepository.findInstrumentoIdsWithOpenBooking(instrumentoIds, TERMINAL_STATUSES)` (query JPQL `SELECT DISTINCT a.instrumentoId FROM AgendamentoCalibracao a WHERE a.instrumentoId IN :ids AND a.status NOT IN :terminal`) → `Set<UUID>`
  - Aplicar o mesmo padrão de carregamento em lote (`findAllById` por página) em `InstrumentoService.list`, `AgendamentoService.list` e `CertificadoService.list`.
- **Rationale**: Reduz o custo do Painel de Vencimentos sobre 1.223 instrumentos de **~2.447 queries** para **4 queries fixas** (`SELECT page` + `COUNT` + `IN terceirizadas` + `IN agendamentos abertos`)!

---

## 4. Transactional Outbox + Kafka `DefaultErrorHandler` / `DeadLetterPublishingRecoverer` + Ordem CQRS

- **Decision**:
  - **Publicação Confiável (Outbox + Callback):**
    - Em `scheduling-service` e `integration-service`, adicionar entidade `OutboxEvent` (`outbox_events`) salva **dentro da mesma transação JPA** antes do commit.
    - No `AFTER_COMMIT`, o publisher tenta o envio imediato com `.whenComplete((res, ex) -> ...)` (marcando `PUBLISHED` em sucesso ou incrementando `attempts` + `lastError` + `log.error` + métrica `fabrica.kafka.publish.errors` em falha).
    - Um relay `@Scheduled` protegido por `@SchedulerLock` reprocessa registros `PENDING` que tenham falhado durante queda momentânea do broker!
    - Em `iam-service` e `equipment-service`, adicionar `.whenComplete(...)` com `log.error` + métrica `fabrica.kafka.publish.errors` no `TechnicianEventPublisher` e `EquipmentEventPublisher`.
  - **Consumo Confiável (`DefaultErrorHandler` + DLT):**
    - Em `scheduling-service` e `integration-service`, configurar `CommonErrorHandler` (`DefaultErrorHandler` com `DeadLetterPublishingRecoverer` usando `KafkaTemplate<String, String>` e `FixedBackOff(1000L, 2L)` — ou configurável via propriedade para testes rápidos!) e remover os `try/catch` que engoliam exceções nos `@KafkaListener`. Assim, falhas transitórias sofrem retry e falhas definitivas/poison pills são enviadas automaticamente para `<topic>.DLT`.
  - **Ordem de Eventos CQRS:**
    - Em `SnapshotSyncService`, ler `payload.updatedAt` (ISO-8601 `Instant`) e comparar com `snap.getUpdatedAt()`. Se `incomingUpdatedAt != null && snap.getUpdatedAt() != null && incomingUpdatedAt.isBefore(snap.getUpdatedAt())`, preservar o snapshot mais novo e apenas marcar o `eventId` como processado.

---

## 5. Segurança de Produção, CORS, RBAC Operacional e ShedLock

- **Decision**:
  - **ShedLock (`net.javacrumbs.shedlock:shedlock-spring:5.10.2` + `shedlock-provider-jdbc-template:5.10.2`):** habilitado em `scheduling-service` e `integration-service` via `@EnableSchedulerLock(defaultLockAtMostFor = "PT5M")` + `JdbcTemplateLockProvider`, anotando os métodos `@Scheduled` de `VencimentoMonitorService`, `CertificatePollingService` e os Outbox Relays com `@SchedulerLock`.
  - **CORS:** configurar `CorsConfigurationSource` nos 4 `SecurityConfig` lendo `app.cors.allowed-origins` (padrão `http://localhost:3000,http://localhost:4200,http://localhost:5173` em dev; explícito via env em prod).
  - **RBAC Operacional:** em `scheduling-service` (`SecurityConfig`), restringir `POST /api/v1/monitoramento/executar` a `hasRole("ADMINISTRADOR")`; em `integration-service` (`SecurityConfig`), restringir `POST /api/v1/integracoes/sincronizar` a `hasRole("ADMINISTRADOR")`.
  - **Perfis `application-prod.yml`:** adicionados nos 4 microserviços removendo fallbacks hardcoded (`${JWT_SECRET}`, `${DB_PASSWORD}`, `${IAM_SEED_ADMIN_PASSWORD}` obrigatórios), definindo `ddl-auto: validate`, `spring.flyway.enabled: true` e `jwt.expiration: 900000` (15 min) no `iam-service`.

---

## 6. Dockerfiles Multi-Stage & CI GitHub Actions

- **Decision**:
  - Adicionar `Dockerfile` multi-stage em cada um dos 4 microserviços (stage 1 `maven:3.9-eclipse-temurin-21` construindo apenas o módulo + dependências `-am`; stage 2 `eclipse-temurin:21-jre-alpine` executando sob usuário non-root `fabrica` com `HEALTHCHECK` apontando para `/api/v1/health`).
  - Adicionar `.github/workflows/ci.yml` disparando em `push`/`pull_request` para `main`: build + `mvn test -B` com JDK 21 e validação `docker compose config -q` nos 3 arquivos Compose (`base`, `observability.dev`, `observability.prod`).
