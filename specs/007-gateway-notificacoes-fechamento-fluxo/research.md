# Research & Technical Decisions — Spec 007 (Fechamento do Fluxo, API Gateway e Notificações)

**Feature**: `007-gateway-notificacoes-fechamento-fluxo` | **Date**: 2026-11-30

---

## Decision 1: Stack do `api-gateway` — Spring Cloud Gateway (WebFlux/Netty) com Spring Cloud `2023.0.3`

- **Decision**: Adotar `org.springframework.cloud:spring-cloud-dependencies:2023.0.3` (release train oficial para Spring Boot `3.2.x`) com `spring-cloud-starter-gateway` (reativo/Netty) na porta `8080`, reutilizando `JwtTokenValidator` e `SensitiveDataMaskingConverter` do `fabrica-platform-common`.
- **Rationale**:
  - `fabrica-platform-common` depende apenas de `spring-web` (sem `spring-webmvc` nem Tomcat), permitindo reuso direto no WebFlux sem conflito de servidor embutido.
  - O Gateway reativo suporta streaming não-bloqueante do PDF de certificados (`/api/v1/integracoes/{id}/certificado/pdf`), `GlobalFilter` nativo para pré-validação JWT + `X-Correlation-Id` + rate limiting em memória (sem exigir Redis adicional para subir o stack), e propagação automática de contexto W3C `traceparent` com `micrometer-tracing-bridge-otel` + `reactor.core.publisher.Hooks.enableAutomaticContextPropagation()`.
- **Alternatives Considered**:
  - *Spring Cloud Gateway MVC (Servlet)*: mais novo na linha `2023.0.x` com ecossistema menor de filtros e menos exemplos maduros de fallback reativo.
  - *Nginx / Traefik*: exigiria duplicar validação JWT fora da stack Java/Spring Boot e não se beneficiaria dos testes JUnit/Maven do monorepo.

## Decision 2: Rate Limiting e Fallback RFC 7807 no `api-gateway` sem Dependência de Redis

- **Decision**: Implementar um `GlobalFilter` leve de Token Bucket em memória por chave (`IP` ou `subject` do JWT quando autenticado, configurável via `gateway.rate-limit.requests-per-second` e `burst-capacity`) retornando `429 Too Many Requests` em `application/problem+json`, somado a um `ErrorWebExceptionHandler` global traduzindo falhas de conexão/timeout downstream (`ConnectException`, `TimeoutException`, `ResponseStatusException`) para `503 Service Unavailable` / `504 Gateway Timeout` em RFC 7807.
- **Rationale**: Atende integralmente a proteção contra abuso e padronização RFC 7807 sem adicionar um container extra de Redis apenas para a demonstração acadêmica (em produção multi-réplica, o filtro pode ser substituído pelo `RedisRateLimiter` sem alterar contratos).

## Decision 3: Cancelamento Externo no Metrika (`system-api-mock`)

- **Decision**: Inspecionado `system-api-mock/backend/app/routers/calibracoes.py:564`: o Metrika expõe `DELETE /api/v1/calibracoes/{id}` retornando `204 No Content` (exclusão lógica com recálculo do resumo do equipamento e trilha de auditoria). O `MetrikaApiClient.cancelCalibration(externalCalibrationId)` invocará esse endpoint com reauth `401` e retry `5xx`/timeout, tratando `204` e `404` como sucesso idempotente.
- **Rationale**: Alinhamento direto ao contrato real do mock sem depender de alteração externa no `system-api-mock`.

## Decision 4: Proxy Autenticado do PDF do Certificado

- **Decision**: `MetrikaApiClient.downloadCertificatePdf(externalCalibrationId)` chamará `GET /api/v1/calibracoes/{id}/certificado` com Bearer Token do Metrika (reauth `401` + retry `5xx`), retornando `byte[]`. O `IntegracaoController` exporá `GET /api/v1/integracoes/{agendamentoId}/certificado/pdf`, verificando `actor.canAccessFilial(integracao.getFilialId())`, exigindo status `CERTIFICADO_COLETADO` (ou `externalCalibrationId` presente com certificado coletado) e devolvendo `ResponseEntity<byte[]>` com `Content-Type: application/pdf` e `Content-Disposition: attachment; filename="certificado-<num>.pdf"`.
- **Rationale**: Mantém 100% do isolamento ACL (Princípio VI) — credenciais do Metrika nunca saem do `integration-service`.

## Decision 5: Rigor Metrológico na Validação (`APROVADO` vs `REPROVADO`)

- **Decision**: Remover a atualização de `dataUltimaCalibracao`, `dataProximaCalibracao` e `ultimoNumeroCertificado` de `SagaOrchestratorService.handleCertificateCollected` e movê-la para `CertificadoService.validar(...)` **somente** quando `request.statusValidacao() == APROVADO`. Quando `REPROVADO`, preservar `dataProximaCalibracao` do snapshot e, se `Boolean.TRUE.equals(request.reagendarCorretiva())`, criar automaticamente novo `AgendamentoCalibracao` em `PENDENTE_APROVACAO` (`TipoOrigemAgendamento.MANUAL`, observação referenciando o certificado reprovado).
- **Impacto em Testes Existentes**: Em `SchedulingKafkaSagaIntegrationTest`, a asserção de `dataProximaCalibracao` será movida para **após** o `POST /api/v1/certificados/{id}/validar` (`APROVADO`), validando explicitamente que antes da validação a data ainda não avançou.

## Decision 6: Sincronização Dinâmica de `DIAS_ANTECEDENCIA_AVISO`

- **Decision**: Adicionar tópico `equipment.parameter.events` no `equipment-service` (`EquipmentEventPublisher`), publicando `ParameterUpdated` (`chave`, `filialId` [`"GLOBAL"` ou UUID], `valor`, `updatedAt`) em `ParametroService.upsert`. No `scheduling-service`, criar entidade `ParametroSnapshot` (`scheduling_db.parametro_snapshots`, Flyway `V2__parametro_snapshots.sql`), consumer em `CqrsSnapshotConsumer` e helper `ParametroSnapshotResolver` que resolve o inteiro `DIAS_ANTECEDENCIA_AVISO` em lote por conjunto de `filialId`s (1 única query `findByChave("DIAS_ANTECEDENCIA_AVISO")`), com fallback para `scheduling.monitor.dias-antecedencia` (`30`).
- **Rationale**: Zero chamadas síncronas HTTP entre `scheduling-service` e `equipment-service` (mantém 100% do Princípio II — CQRS assíncrono) e `O(1)` queries no painel e no monitor.

## Decision 7: Importação da Planilha `AN-NR-MAN-1001` (`.xlsx` e `.csv`)

- **Decision**: Adicionar `org.apache.poi:poi-ooxml:5.2.5` apenas no `equipment-service` para leitura nativa de planilhas `.xlsx` (`SEMESTRAL` = 180 dias, `ANUAL` = 365 dias) + parser CSV UTF-8 sem dependências extras. O endpoint `POST /api/v1/instrumentos/importacao` (`@RequestParam("file") MultipartFile`, `@RequestParam(required = false) UUID filialId`) realiza upsert idempotente por `(filialId, tag)`, cria automaticamente `Departamento` e `EmpresaTerceirizada` ausentes, e inclui campos opcionais de cronograma inicial (`dataUltimaCalibracao`, `dataProximaCalibracao`, `ultimoNumeroCertificado`) no payload do evento `InstrumentCreated`/`InstrumentUpdated` — que o `SnapshotSyncService` do `scheduling-service` preenche apenas quando o snapshot ainda não possui datas preenchidas (não sobrescrevendo histórico já gerido pelo `scheduling-service`).
- **Rationale**: Carrega os 1.223 instrumentos da `AN-NR-MAN-1001` em segundos já populando o painel de vencimentos, sem acoplar o `equipment-service` ao banco do `scheduling-service`.

## Decision 8: Novo Bounded Context `notification-service` (E-mail SMTP + Webhook HTTP)

- **Decision**: Criar o 5º microserviço `notification-service` (porta `8085`, banco isolado `notification_db`, Flyway `V1__init.sql`), com `spring-boot-starter-mail` (`JavaMailSender`) para e-mail SMTP e `RestClient` (Spring Boot 3.2 nativo) para Webhook HTTP POST JSON (compatível com Slack/Teams/WhatsApp Bridge, com suporte a header opcional `X-Webhook-Secret` e payload estruturado `{eventId, eventType, filialId, title, message, occurredAt, metadata}`). Em desenvolvimento (`docker-compose.stack.yml`), usar **Mailpit** (`axllent/mailpit:v1.21`, SMTP `1025`, Web UI `8025`) para visualização real dos e-mails enviados; em produção (`application-prod.yml`), exigir `MAIL_HOST`, `MAIL_USERNAME` e `MAIL_PASSWORD` *fail-fast*.
- **Governance (Constitution v1.1.0)**: A adição de `api-gateway` e `notification-service` (`notification_db`) expande formalmente a topologia da Constitution v1.0.0 (`4` microserviços → `api-gateway` + `5` microserviços), registrada em `ADR-007` e submetida para aprovação como emenda `MINOR` (`Constitution v1.1.0`).

## Decision 9: Stack Completa Docker Compose (`docker-compose.stack.yml`)

- **Decision**: Manter `docker-compose.yml` intocado (infra leve PostgreSQL + Kafka para dev via Maven local) e criar `docker-compose.stack.yml` na raiz de `fabrica-backend` orquestrando: `postgres` (5 bancos via `init-databases.sql`), `kafka`, `mailpit`, `metrika-mock` (build leve Python/FastAPI apontando para `../system-api-mock/backend` via `infra/metrika/Dockerfile`), `iam-service`, `equipment-service`, `scheduling-service`, `integration-service`, `notification-service` e `api-gateway` (`8080`). Todos os serviços sobem na mesma rede `fabrica-net`, compatível com sobreposição opcional de `docker-compose.observability.dev.yml` ou `prod.yml`!
