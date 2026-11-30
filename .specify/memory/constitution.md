# Fabrica Backend — Sistema de Automação de Calibração de Instrumentos Constitution

## Core Principles

### I. Spec-First Obrigatório (SDD — NON-NEGOTIABLE)
Nenhuma funcionalidade, contrato, migração ou refatoração de código de produção PODE ser iniciada sem que exista uma especificação aprovada em `specs/<NNN>-<feature>/` contendo, no mínimo, `spec.md`, `plan.md`, `data-model.md`, `contracts/` e `tasks.md`. O código DEVE derivar dos artefatos de especificação, e qualquer alteração de requisito durante a codificação DEVE atualizar primeiro a especificação antes de modificar a implementação.

*Rationale*: Este repositório é o objeto empírico de estudo do TCC sobre a eficácia do Specification-Driven Development (SDD); manter a especificação como fonte primária de verdade é condição essencial para mensurar previsibilidade, redução de ambiguidades e retrabalho.

### II. Isolamento por Bounded Context e Database-per-Service
A arquitetura DEVE manter cinco microserviços independentes — `iam-service`, `equipment-service`, `scheduling-service`, `integration-service` e `notification-service` — cada um com seu próprio banco de dados isolado (`iam_db`, `equipment_db`, `scheduling_db`, `integration_db`, `notification_db`), além do módulo de borda stateless `api-gateway` (sem banco de dados) e da biblioteca estritamente técnica sem domínio `fabrica-platform-common`. Nenhum serviço PODE acessar diretamente o banco de dados de outro serviço. A replicação de dados de leitura entre contextos DEVE ocorrer exclusivamente de forma assíncrona via eventos Apache Kafka (CQRS com snapshots read-only).

*Rationale*: Garante baixo acoplamento, autonomia de evolução por domínio (DDD) e aderência às referências arquiteturais adotadas no TCC.

### III. Contratos Explícitos, Versionados e Padrão RFC 7807
Todas as APIs REST DEVEM ser versionadas sob o prefixo `/api/v1/...`, formalizadas em arquivos OpenAPI 3.1 dentro de `specs/<NNN>/contracts/` antes da codificação, e retornar erros estritamente no formato `application/problem+json` (RFC 7807). Todos os eventos e comandos Kafka DEVEM possuir contrato versionado em JSON Schema / AsyncAPI contendo obrigatoriamente os metadados `eventId` (UUID), `eventType`, `occurredAt` (ISO-8601 UTC), `correlationId` e `schemaVersion`.

*Rationale*: Contratos formais e explícitos eliminam ambiguidades entre produtores, consumidores, frontend e integrações externas, viabilizando testes de contrato automatizados.

### IV. Test-First Guiado pela Especificação (TDD — NON-NEGOTIABLE)
Todo critério de aceitação descrito em formato Given/When/Then em `spec.md` DEVE possuir ao menos um teste automatizado correspondente (unitário, de contrato ou de integração). Os testes DEVEM ser escritos e executados no estado vermelho antes da implementação da funcionalidade (ciclo Red-Green-Refactor) e DEVEM passar integralmente via `mvn test` antes de qualquer commit de conclusão de tarefa.

*Rationale*: Assegura rastreabilidade direta entre requisitos especificados e comportamento verificado em código, validando a hipótese do TCC sobre facilitação da escrita de testes via SDD.

### V. Segurança, RBAC e Isolamento Multi-Tenant
Todas as rotas de negócio (exceto autenticação e health checks) DEVEM exigir autenticação via JWT assinado emitido pelo `iam-service`. A autorização DEVE aplicar RBAC com, no mínimo, os perfis `ADMIN` e `INSTRUMENTADOR`. Todas as entidades de negócio DEVEM suportar isolamento lógico por filial (`filialId`), impedindo acesso cruzado não autorizado entre unidades fabris. Segredos, senhas e tokens NUNCA PODEM ser persistidos em texto puro ou expostos em logs.

*Rationale*: Protege a rastreabilidade metrológica exigida por auditorias industriais e garante aderência a boas práticas de segurança desde a primeira entrega acadêmica.

### VI. Resiliência e Isolamento de Integrações Externas (ACL)
Toda comunicação com sistemas externos — em especial o mock da empresa terceirizada (`system-api-mock` / Metrika) — DEVE ficar encapsulada exclusivamente no `integration-service`, atuando como Camada Anticorrupção (ACL). A integração DEVE suportar reautenticação automática, retries com backoff, idempotência na criação de calibrações, rastreamento de logs de integração e isolamento de falhas via Dead-Letter Queue (DLQ), sem bloquear os demais microserviços. A coleta de certificados DEVE operar via rotina em segundo plano (polling) compatível com o contrato REST do Metrika.

*Rationale*: Como o sistema da terceirizada não disponibiliza webhooks nem contratos oficiais, o isolamento na ACL protege o domínio interno contra mudanças externas e falhas transitórias de rede.

### VII. Rastreabilidade Acadêmica Contínua (TCC)
Toda execução de fase do SpecKit (`constitution`, `specify`, `clarify`, `plan`, `tasks`, `implement`, `analyze`) DEVE gerar atualização versionada na pasta `Documentos auxiliares/` do repositório `tcc1`, registrando: data, comandos executados, decisões arquiteturais (ADRs), ambiguidades detectadas antes da codificação, métricas de esforço/artefatos/testes e observações críticas sobre o uso do GitHub Spec Kit.

*Rationale*: Garante coleta sistemática e auditável de evidências primárias ao longo de todo o ciclo de desenvolvimento, evitando reconstrução retroativa na redação do TCC.

## Technical Stack & Architectural Constraints

- **Linguagem e Runtime:** Java 21 (LTS) com Apache Maven 3.9+ em estrutura multi-módulo na raiz do repositório.
- **Framework Backend:** Spring Boot `3.2.x` (`spring-boot-starter-web`, `spring-boot-starter-data-jpa`, `spring-boot-starter-validation`, `spring-boot-starter-security` onde aplicável, `spring-kafka`).
- **Persistência:** PostgreSQL (um banco isolado por microserviço) orquestrado via `docker-compose.yml` para desenvolvimento local e demonstração; banco H2 em memória para execução rápida e determinística dos testes automatizados.
- **Mensageria:** Apache Kafka em modo KRaft via `docker-compose.yml` para execução local; `EmbeddedKafka` (Spring Kafka Test) para testes de integração assíncrona.
- **Alinhamento ao Domínio Industrial:** A modelagem de instrumentos, departamentos/áreas, agendamentos e certificados DEVE cobrir os atributos operacionais mapeados na planilha `AN-NR-MAN-1001 v 07 - Registro de Calibração..xlsx` (TAG, etiqueta anterior, cor, instrumento, área/departamento, localização, equipamento, range, faixa de uso, criticidade PCC/PPRO/Norma/Controle, periodicidade semestral/anual, datas de calibração, nº de certificado atual/anterior, erros/tolerâncias, nº SAP/Plano, empresa terceirizada, responsável pela validação e status).
- **Escopo v1 (Acadêmico):**
  - `001-iam-instrumentadores` (`iam-service`): autenticação JWT, health check e CRUD de instrumentadores.
  - `002-cadastros-equipamentos` (`equipment-service`): CRUD de filiais, departamentos/áreas, empresas terceirizadas, instrumentos e parâmetros + eventos CQRS.
  - `003-agendamento-certificados` (`scheduling-service`): snapshots CQRS, monitoramento de vencimentos, aprovação manual/automática, ciclo de vida do agendamento, gestão e validação de certificados + Saga Orchestrator.
  - `004-integracao-terceirizada` (`integration-service`): integração REST/JWT com `system-api-mock` (Metrika), abertura de calibrações e polling de certificados + publicação do evento `CalibrationConcluded` (contrato preparado para futura integração com ERP SAP fora do escopo operacional da v1).
  - `005-observabilidade-otel-grafana`: instrumentação transversal OpenTelemetry (traces, métricas e logs `ERROR`/`CRITICAL`) e Grafana LGTM Stack com composes segregados `dev` e `prod`.
  - `006-hardening-arquitetural-producao`: `fabrica-platform-common` (sem domínio), Flyway, eliminação de `N+1`, Transactional Outbox, Kafka DLT, ordem CQRS, ShedLock, `application-prod.yml` *fail-fast*, Dockerfiles non-root e CI.
  - `007-gateway-notificacoes-fechamento-fluxo`: `api-gateway` (porta `8080`, Spring Cloud Gateway), `notification-service` (porta `8085`, `notification_db`, SMTP + Webhook HTTP), proxy PDF autenticado, propagação de cancelamento externo, rigor metrológico na validação (`APROVADO`/`REPROVADO`), sincronização dinâmica de `DIAS_ANTECEDENCIA_AVISO`, importação `AN-NR-MAN-1001` e `docker-compose.stack.yml`.

## Development Workflow & TCC Evidence Gates

1. **Fluxo Obrigatório por Feature:** `/speckit-specify` → `/speckit-clarify` (quando houver ambiguidades) → `/speckit-plan` → `/speckit-tasks` → `/speckit-analyze` (verificação de consistência) → `/speckit-implement`.
2. **Revisão Humana Obrigatória:** Cada `spec.md` e `plan.md` DEVE ser validado pelo time antes do avanço para a fase seguinte.
3. **Estratégia de Branches:** Toda feature SDD DEVE ser desenvolvida em branch dedicada (`<NNN>-<feature-name>` ou `sdd/<escopo>`), com commits semânticos (`docs:`, `feat:`, `test:`, `chore:`, `fix:`) e preservação do histórico pré-SpecKit para fins comparativos no TCC.
4. **Quality Gates antes de Merge:**
   - Todos os testes automatizados (`mvn test`) verdes sem skips indevidos;
   - Aderência verificada entre código, contratos em `contracts/` e critérios de aceitação da `spec.md`;
   - Atualização registrada e commitada em `tcc1/Documentos auxiliares/`.

## Governance

- Esta `Constitution` prevalece sobre convenções informais ou decisões ad-hoc durante o desenvolvimento do `fabrica-backend`.
- **Procedimento de Emenda:** Qualquer alteração nos princípios ou restrições técnicas DEVE ser proposta explicitamente, aprovada pela equipe, registrada com justificativa em um ADR em `tcc1/Documentos auxiliares/03-registro-decisoes-adrs/` e aplicada via atualização versionada deste arquivo.
- **Política de Versionamento (SemVer):**
  - `MAJOR`: Remoção ou redefinição incompatível de princípio arquitetural ou metodológico.
  - `MINOR`: Adição de novo princípio, microserviço ou expansão material de governança.
  - `PATCH`: Refinamentos textuais, esclarecimentos ou correções sem impacto normativo.
- **Revisão de Conformidade:** Todo `plan.md` DEVE executar a seção *Constitution Check* explicitando conformidade com os Princípios I a VII; qualquer exceção temporária DEVE ser registrada na tabela *Complexity Tracking* com justificativa formal.

**Version**: 1.1.0 | **Ratified**: 2026-11-29 | **Last Amended**: 2026-11-30 (ADR-007: adição de `api-gateway` e `notification-service`)
