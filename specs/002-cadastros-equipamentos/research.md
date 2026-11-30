# Research & Technical Decisions: 002-cadastros-equipamentos

**Date**: 2026-11-29  
**Feature**: `specs/002-cadastros-equipamentos/spec.md`  
**Constitution**: `.specify/memory/constitution.md` (v1.0.0)

---

## 1. Migração Brownfield do `equipment-service`

- **Decision**: Migrar `equipment-service/pom.xml` para herdar o POM pai multi-módulo (`com.fabrica:fabrica-backend:0.1.0-SNAPSHOT`, Java 21, Spring Boot `3.2.0`), evoluir as entidades `Filial`, `EmpresaTerceirizada`, `Instrumento` e `Parametro*`, criar a nova entidade `Departamento` e substituir o enum `Criticidade` (`PCC`, `PPRO`, `NORMAL`) por `ClassificacaoInstrumento` (`PCC`, `PPRO`, `NORMA`, `CONTROLE`), além de adicionar `FrequenciaCalibracao` (`SEMESTRAL`, `ANUAL`, `PERSONALIZADA`).
- **Rationale**:
  - A planilha real `AN-NR-MAN-1001 v 07` possui colunas explícitas para `PCC`, `PPRO`, `NORMA`, `CONTROLE`, `EQUIPAMENTO CRÍTICO?`, `ÁREA` (8 setores distintos), `FREQUÊNCIA` (abas `SEMESTRAL` e `ANUAL`), `ETIQUETA ANTERIOR` e `EMPRESA`.
  - Manter o modelo anterior deixaria de fora departamentos normalizados, periodicidade de calibração, vínculo com terceirizada padrão, soft delete (`ativo`) e classificações `NORMA`/`CONTROLE`.
- **Alternatives considered**:
  - *Manter `area` como `String` livre em `Instrumento`*: rejeitada por violar o requisito explícito da Fábrica (cadastro próprio de Departamentos/Áreas) e permitir inconsistências de digitação.

---

## 2. Segurança Stateless via JWT Compartilhado (Sem Acoplamento de Banco)

- **Decision**: Adicionar `spring-boot-starter-security` e `jjwt` (`0.11.5`) ao `equipment-service` com um `JwtAuthenticationFilter` puramente **stateless** que valida assinatura HMAC-SHA256 (`jwt.secret`), expiração e `tokenType == ACCESS`, extraindo `uid`, `sub` (login), `role` (`ADMINISTRADOR`/`INSTRUMENTADOR`) e `filialId` (`"-1"` ou UUID string da filial) para compor `AuthenticatedActor`. Rotas `/api/v1/health` permanecem públicas; demais rotas `/api/v1/**` exigem Bearer JWT válido e respostas `401`/`403` em `application/problem+json` (RFC 7807).
- **Rationale**:
  - Cumpre os Princípios II (*Database-per-Service*, zero consulta ao `iam_db`) e V (Segurança JWT + RBAC + Multi-Tenancy) da Constitution.
  - Reutiliza o mesmo contrato de claims emitido pelo `iam-service` na Spec `001`.
- **Alternatives considered**:
  - *Chamada HTTP síncrona ao `iam-service` em cada requisição*: rejeitada por criar acoplamento temporal e ponto único de falha síncrono entre microserviços.

---

## 3. Regras de Identidade de Filial, Unicidade e Inativação Segura

- **Decision**:
  - `Filial.id`, `Departamento.id`, `EmpresaTerceirizada.id` e `Instrumento.id` utilizam `UUID`.
  - Normalização de `CNPJ` em `Filial` e `EmpresaTerceirizada`: remoção de pontuação (`replaceAll("\\D", "")`) e validação de 14 dígitos numéricos (`^\d{14}$`), com unicidade global.
  - Unicidade escopada por filial (`filial_id`): `Departamento.nome` (normalizado uppercase/trim e comparado case-insensitive) e `Instrumento.tag` (normalizado uppercase/trim e comparado case-insensitive) são únicos dentro da mesma `filial_id`, permitindo nomes/TAGs iguais em plantas diferentes.
  - Bloqueio referencial na inativação lógica (`409 Conflict` RFC 7807):
    - `Filial` não pode ser inativada se existir `Departamento` ativo ou `Instrumento` ativo vinculado.
    - `Departamento` não pode ser inativado se existir `Instrumento` ativo vinculado.
    - `EmpresaTerceirizada` não pode ser inativada se existir `Instrumento` ativo referenciando-a como `terceirizadaPadrao`.
- **Rationale**:
  - Garante integridade de dados e rastreabilidade metrológica em auditorias industriais (FR-001 a FR-010).

---

## 4. Mensageria CQRS (4 Tópicos Kafka com Envelope Padrão)

- **Decision**: Substituir o tópico ad-hoc legado `instrument-created-topic` (que só disparava quando `agendamentoAutomatico == true`) pelos 4 tópicos padronizados da arquitetura:
  - `equipment.instrument.events`: `InstrumentCreated`, `InstrumentUpdated`, `InstrumentDeactivated` (emitido para **todos** os instrumentos — automáticos ou manuais).
  - `equipment.department.events`: `DepartmentCreated`, `DepartmentUpdated`, `DepartmentDeactivated`.
  - `equipment.vendor.events`: `VendorCreated`, `VendorUpdated`, `VendorDeactivated`.
  - `equipment.tenant.events`: `TenantCreated`, `TenantUpdated`, `TenantDeactivated`.
  - Publicação sempre após commit transacional (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)`) com envelope padrão (`eventId`, `eventType`, `occurredAt`, `correlationId`, `schemaVersion = "1.0"`, `payload`), controlado por `equipment.kafka.enabled` (`true` em `dev`, `false` nos testes unitários/MVC padrão e `true` nos testes `@EmbeddedKafka`).
- **Rationale**:
  - Garante que o `scheduling-service` (Spec `003`) receba snapshots completos de **todos** os instrumentos (inclusive os de aprovação manual), departamentos e terceirizadas.
- **Alternatives considered**:
  - *Publicar todos os eventos em um único tópico genérico `equipment.events`*: rejeitada para manter consistência direta com a arquitetura de tópicos por agregado e facilitar o consumo seletivo (ex.: `iam-service` pode assinar apenas `equipment.tenant.events`).

---

## 5. Parâmetros Operacionais (Precedência Filial → Global)

- **Decision**: Preservar e evoluir `ParametroMetadado`, `ParametroValor` e `ParametroListaValores` com seed inicial idempotente (`ParametroSeeder`) criando:
  - `DIAS_ANTECEDENCIA_AVISO` (`NUMERO`, `porFilial = true`, valor global `"-1"` = `"30"`).
  - `TIPO_CERTIFICADO_PADRAO` (`LISTA`, `porFilial = true`, valor global `"-1"` = `"Rastreado"`, opções `["Rastreado", "RBC"]`).
  - Endpoint `GET /api/v1/parametros?filialId=...` resolve o valor efetivo com fallback automático para `"-1"` quando a filial não tiver sobrescrita, e `PUT /api/v1/parametros/{chave}` permite atualizar o valor global (admin global) ou por filial (admin da filial/global), validando `TipoValor` (`NUMERO`, `BOOLEAN`, `LISTA`, `TEXTO`).
- **Rationale**:
  - Aproveita o modelo já iniciado na `main` (evitando descarte desnecessário) enquanto adiciona validação, governança RBAC e contrato REST formal.
