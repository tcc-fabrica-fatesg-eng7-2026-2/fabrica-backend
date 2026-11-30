# Data Model — Spec 007 (Fechamento do Fluxo, API Gateway e Notificações)

**Feature**: `007-gateway-notificacoes-fechamento-fluxo` | **Date**: 2026-11-30

---

## 1. Alterações em `scheduling_db` (`scheduling-service`)

### Nova Migração: `scheduling-service/src/main/resources/db/migration/V2__parametro_snapshots.sql`

```sql
CREATE TABLE IF NOT EXISTS parametro_snapshots (
    id VARCHAR(120) PRIMARY KEY,
    chave VARCHAR(100) NOT NULL,
    filial_id VARCHAR(64) NOT NULL,
    valor VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_param_snap_chave_filial
    ON parametro_snapshots (chave, filial_id);
```

- **Chave composta lógica**: `id = chave + ":" + filialId` (onde `filialId` é `"GLOBAL"` para escopo global ou o UUID da filial).
- **Precedência de leitura (`DIAS_ANTECEDENCIA_AVISO`)**: `filialId` específico → `"GLOBAL"` → fallback `scheduling.monitor.dias-antecedencia` (`30`).

---

## 2. Alterações em `integration_db` (`integration-service`)

### Enums estendidos (compatíveis com `VARCHAR(40)` já existente em `V1__init.sql`):
- `StatusIntegracao`: adiciona `CANCELADA` (além de `PENDENTE_ENVIO`, `AGENDADA`, `CERTIFICADO_COLETADO`, `FALHA_ENVIO`).
- `TipoOperacaoIntegracao`: adiciona `BOOKING_CANCELLED` e `PDF_DOWNLOADED`.

*Nota*: Como `V1__init.sql` define `status VARCHAR(40)` e `tipo_operacao VARCHAR(40)` sem `CHECK` restritivo, não há alteração destrutiva de coluna; adiciona-se `V2__cancelamento_indexes.sql` com índice auxiliar para consulta por `agendamento_id` + `status`.

---

## 3. Novo Banco Isolado: `notification_db` (`notification-service`)

### Migração Inicial: `notification-service/src/main/resources/db/migration/V1__init.sql`

#### 3.1 `destinatario_snapshots` (CQRS read-only de `iam.technician.events`)

| Coluna | Tipo SQL | Restrições | Descrição |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | ID do instrumentador/administrador no `iam-service` |
| `nome` | `VARCHAR(150)` | `NOT NULL` | Nome para personalização do e-mail/alerta |
| `email` | `VARCHAR(180)` | `NULL` | E-mail de destino (ignorado no canal SMTP se nulo/vazio) |
| `role` | `VARCHAR(30)` | `NOT NULL` | `ADMINISTRADOR` ou `INSTRUMENTADOR` |
| `filial_id` | `VARCHAR(64)` | `NOT NULL` | UUID da filial ou `"-1"` (admin global) |
| `ativo` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | Apenas destinatários ativos recebem alertas |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL` | Guarda contra eventos CQRS fora de ordem |

#### 3.2 `canais_notificacao` (Configuração de canais externos por filial)

| Coluna | Tipo SQL | Restrições | Descrição |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Identificador do canal |
| `filial_id` | `UUID` | `NOT NULL` | Filial proprietária da configuração |
| `tipo` | `VARCHAR(30)` | `NOT NULL` | `WEBHOOK` ou `EMAIL_EXTRA` |
| `nome` | `VARCHAR(120)` | `NOT NULL` | Rótulo operacional (ex.: "Slack Manutenção", "Grupo Metrologia") |
| `destino` | `VARCHAR(500)` | `NOT NULL` | URL HTTPS/HTTP (Webhook) ou endereço de e-mail (`EMAIL_EXTRA`) |
| `segredo_header` | `VARCHAR(255)` | `NULL` | Segredo opcional enviado em `X-Webhook-Secret` (sempre mascarado em respostas/logs) |
| `eventos_habilitados` | `VARCHAR(300)` | `NOT NULL` | Lista CSV de eventos (ex.: `ALL` ou `BookingFailed,CertificateCollected`) |
| `ativo` | `BOOLEAN` | `NOT NULL DEFAULT TRUE` | Habilita/desabilita sem excluir histórico |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` | Data de criação |
| `updated_at` | `TIMESTAMPTZ` | `NOT NULL` | Data da última atualização |

#### 3.3 `notificacoes` (Histórico auditável de envios)

| Coluna | Tipo SQL | Restrições | Descrição |
|---|---|---|---|
| `id` | `UUID` | `PRIMARY KEY` | Identificador único do envio |
| `filial_id` | `UUID` | `NOT NULL` | Escopo multi-filial |
| `evento_origem_id` | `UUID` | `NULL` | `eventId` do evento Kafka de origem |
| `tipo_evento` | `VARCHAR(80)` | `NOT NULL` | `CalibrationDueDetected`, `BookingFailed`, `CertificateCollected`, `CalibrationConcluded`, `BookingCancelled` |
| `canal` | `VARCHAR(20)` | `NOT NULL` | `EMAIL` ou `WEBHOOK` |
| `destinatario` | `VARCHAR(500)` | `NOT NULL` | Endereço de e-mail ou URL sanitizada do webhook |
| `assunto` | `VARCHAR(200)` | `NOT NULL` | Assunto do e-mail / título do alerta |
| `corpo_resumo` | `VARCHAR(1000)` | `NOT NULL` | Mensagem resumida enviada |
| `status` | `VARCHAR(20)` | `NOT NULL` | `PENDENTE`, `ENVIADA` ou `FALHA` |
| `tentativas` | `INTEGER` | `NOT NULL DEFAULT 0` | Contador de tentativas de despacho |
| `ultimo_erro` | `VARCHAR(500)` | `NULL` | Último erro sanitizado (sem segredos) |
| `enviado_em` | `TIMESTAMPTZ` | `NULL` | Timestamp de entrega bem-sucedida |
| `created_at` | `TIMESTAMPTZ` | `NOT NULL` | Timestamp de criação |

#### 3.4 `eventos_processados` (Idempotência Kafka)

| Coluna | Tipo SQL | Restrições | Descrição |
|---|---|---|---|
| `event_id` | `UUID` | `PRIMARY KEY` | UUID do evento Kafka processado |
| `event_type` | `VARCHAR(80)` | `NOT NULL` | Tipo do evento |
| `processed_at` | `TIMESTAMPTZ` | `NOT NULL` | Timestamp de processamento |

---

## 4. `api-gateway` (Stateless — Sem Banco de Dados)

- O `api-gateway` **não** possui banco de dados próprio (totalmente stateless), mantendo apenas tabela de rotas declarativa e buckets de rate limiting em memória.
