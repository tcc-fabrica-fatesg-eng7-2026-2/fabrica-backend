# Research & Technical Decisions: 001-iam-instrumentadores

**Date**: 2026-11-29  
**Feature**: `specs/001-iam-instrumentadores/spec.md`  
**Constitution**: `.specify/memory/constitution.md` (v1.0.0)

---

## 1. Reconciliação com o Código Existente (Brownfield `iam-service`)

- **Decision**: Evoluir o módulo `iam-service` existente sobre Spring Boot `3.2.0` + Java 21, migrando os endpoints para o prefixo versionado `/api/v1/...`, renomeando os perfis de domínio para `ADMINISTRADOR` e `INSTRUMENTADOR` e evoluindo a entidade `Usuario` para cobrir integralmente o conceito de `Instrumentador` (mantendo o nome de tabela `instrumentadores` e adicionando campos de negócio).
- **Rationale**:
  - A inspeção do `iam-service` na `main` revelou que não há consumidores em produção ainda (apenas 3 testes unitários/MVC), e que o código legado apresentava lacunas críticas: ausência de `JwtAuthenticationFilter` no `SecurityConfig`, ausência de `/health`, retorno de erros em `String` simples sem RFC 7807, ausência de campos cadastrais (`nome`, `matricula`, `email`, `telefone`, `ativo`, `createdAt`, `updatedAt`) e nomenclatura divergente (`ADM`/`INSTRUMENTISTA`).
  - Adotar `/api/v1` e `ADMINISTRADOR`/`INSTRUMENTADOR` desde a Spec `001` elimina dívida técnica antes da integração com o frontend e com os serviços `002`, `003` e `004`.
- **Alternatives considered**:
  - *Manter `/api/auth` legado e criar `/api/v1` em paralelo*: rejeitada por YAGNI e duplicação desnecessária em projeto acadêmico sem clientes externos em produção.
  - *Manter `Role.ADM` / `Role.INSTRUMENTISTA`*: rejeitada por conflitar com o vocabulário ubíquo do domínio ("Instrumentador", conforme planilha e requisitos da Fábrica).

---

## 2. Estrutura Multi-Módulo Maven e Infraestrutura Local (`docker-compose.yml`)

- **Decision**: Substituir o `pom.xml` órfão da raiz (Spring Boot `4.1.0` com typo `com.calibratiom-schedule`) e remover o diretório `src/` raiz não utilizado, convertendo a raiz em um POM agregador multi-módulo (`com.fabrica:fabrica-backend:0.1.0-SNAPSHOT`, `<packaging>pom</packaging>`) com parent `spring-boot-starter-parent:3.2.0` e `<java.version>21</java.version>`. Adicionar `docker-compose.yml` com PostgreSQL 16 (script `init-databases.sql` criando `iam_db`, `equipment_db`, `scheduling_db`, `integration_db`) e Apache Kafka em modo KRaft (sem ZooKeeper).
- **Rationale**:
  - Atende ao Princípio II (*Database-per-Service*) e à seção *Technical Stack* da Constitution v1.0.0.
  - Permite rodar `mvn test` na raiz ou por módulo (`mvn -pl iam-service test`) de forma unificada, sem manter arquivos órfãos.
- **Alternatives considered**:
  - *Deixar a reestruturação do POM raiz para uma spec separada*: rejeitada porque `iam-service` já precisa herdar propriedades comuns (Java 21, Spring Boot 3.2.0, PostgreSQL, Spring Kafka) e rodar junto ao Docker Compose desde a Spec `001`.

---

## 3. Autenticação JWT, Filtro de Segurança e Inativação Imediata

- **Decision**:
  - Emitir dois tipos explícitos de JWT assinados com HMAC-SHA256 (`jjwt 0.11.5`): `accessToken` (expiração padrão 1h, claim `tokenType=ACCESS`, claims `sub=login`, `uid=<uuid>`, `role`, `filialId`) e `refreshToken` (expiração padrão 24h, claim `tokenType=REFRESH`, claim `sub=login`).
  - Implementar `JwtAuthenticationFilter` (`OncePerRequestFilter`) registrado antes de `UsernamePasswordAuthenticationFilter` no `SecurityConfig`.
  - Para garantir o requisito de borda (*usuário inativado não pode executar operações mesmo com token ainda não expirado*), o `JwtAuthenticationFilter` validará a assinatura/expiração/`tokenType == ACCESS` e consultará o status `ativo` do usuário no `InstrumentadorRepository` local do `iam-service`.
  - No fluxo `/api/v1/auth/refresh`, exigir `tokenType == REFRESH` e usuário `ativo == true`, recusando tokens de acesso ou contas inativas com `401 Unauthorized` (RFC 7807).
- **Rationale**:
  - Corrige a ausência de filtro JWT identificada no `SecurityConfig` anterior (onde rotas autenticadas não aceitavam Bearer token).
  - Resolve o bloqueio imediato de usuários inativados sem introduzir infraestrutura extra (ex.: Redis), aproveitando o banco local `iam_db` de baixa latência.
- **Alternatives considered**:
  - *Blacklist distribuída em Redis*: rejeitada por complexidade desnecessária no escopo acadêmico v1 (documentada em *Assumptions* da spec).
  - *Validação puramente stateless sem checar `ativo`*: rejeitada porque violaria o Edge Case da spec sobre bloqueio imediato após inativação.

---

## 4. Padronização de Erros (RFC 7807) e Validação de Entrada

- **Decision**: Utilizar `org.springframework.http.ProblemDetail` (nativo do Spring Framework 6 / Spring Boot 3.2) via `@RestControllerAdvice` (`GlobalExceptionHandler`) retornando sempre `Content-Type: application/problem+json` com `type`, `title`, `status`, `detail`, `instance` e propriedade adicional `errors` (lista de `{field, code, message}`) em erros de validação (`422 Unprocessable Entity` ou `400 Bad Request` — adotaremos `422` para erros de validação de campo seguindo a convenção já presente no `system-api-mock`, e `400` para JSON malformado).
- **Rationale**:
  - Cumpre integralmente o Princípio III da Constitution e alinha a semântica de erros do backend ao padrão RFC 7807 adotado no ecossistema do projeto.
- **Alternatives considered**:
  - *DTO customizado de erro fora da RFC 7807*: rejeitada por violar diretamente a Constitution.

---

## 5. Estratégia de Persistência, Unicidade Case-Insensitive e Perfis Spring

- **Decision**:
  - Normalizar `login` e `email` (`trim().toLowerCase(Locale.ROOT)`) na camada de serviço antes de persistir e consultar, acompanhado de índices/constraints `UNIQUE` no banco e métodos `IgnoreCase` no repositório JPA.
  - Perfil padrão (`application.yml`): PostgreSQL (`jdbc:postgresql://localhost:5432/iam_db`, sobrescrevível via variáveis de ambiente `DB_URL`, `DB_USER`, `DB_PASSWORD`, `KAFKA_BOOTSTRAP_SERVERS`, `JWT_SECRET`).
  - Perfil de testes (`src/test/resources/application.yml`): H2 em memória com modo `PostgreSQL` (`jdbc:h2:mem:iamdb;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE`) e `spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}` via `@EmbeddedKafka`.
- **Rationale**:
  - Garante comportamento determinístico de unicidade case-insensitive tanto em PostgreSQL quanto em H2.
  - Mantém `mvn test` 100% autocontido (sem precisar de Docker rodando para executar a suíte TDD).
- **Alternatives considered**:
  - *Testcontainers PostgreSQL + Kafka em todos os testes*: rejeitada por violar a decisão arquitetural ADR-003 (H2 + EmbeddedKafka nos testes automatizados para velocidade e simplicidade na esteira acadêmica).

---

## 6. Publicação de Eventos de Ciclo de Vida no Apache Kafka

- **Decision**:
  - Adicionar `spring-kafka` ao `iam-service` e publicar eventos no tópico `iam.technician.events` usando a chave de partição `instrumentador.id.toString()` para preservar ordem causal por registro.
  - Tipos de evento: `TechnicianCreated`, `TechnicianUpdated`, `TechnicianDeactivated`, encapsulados no envelope padrão definido pela Constitution (`eventId`, `eventType`, `occurredAt`, `correlationId`, `schemaVersion`, `payload`), sem jamais incluir `senha` ou `senhaHash`.
  - Permitir desabilitar o envio físico apenas se necessário via propriedade (habilitado por padrão em `dev` e validado em testes com `@EmbeddedKafka`).
- **Rationale**:
  - Cumpre FR-017, US4 e os Princípios II e III da Constitution, preparando o snapshot `InstrumentadorSnapshot` que será consumido pelo `scheduling-service` na Spec `003`.
- **Alternatives considered**:
  - *Transactional Outbox com Debezium na Spec 001*: rejeitada por excesso de complexidade operacional para o escopo acadêmico v1; a publicação via `KafkaTemplate` após commit transacional (`TransactionSynchronization` / `@TransactionalEventListener(phase = AFTER_COMMIT)`) evita publicar eventos de transações revertidas mantendo simplicidade e confiabilidade.
