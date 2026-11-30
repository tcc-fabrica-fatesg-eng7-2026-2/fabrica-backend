# Data Model & Migrations: 006-hardening-arquitetural-producao

**Feature**: `specs/006-hardening-arquitetural-producao/spec.md`

---

## 1. Entidade `OutboxEvent` (`outbox_events` — `scheduling_db` e `integration_db`)

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK | Identificador do registro de outbox (igual ao `eventId`) |
| `topic` | `topic` | `VARCHAR(120)` | `NOT NULL` | Nome do tópico Kafka destino |
| `messageKey` | `message_key` | `VARCHAR(120)` | `NOT NULL` | Chave de particionamento Kafka |
| `eventType` | `event_type` | `VARCHAR(80)` | `NOT NULL` | Tipo do evento (`BookExternalCalibrationCommand`, `BookingSucceeded`, etc.) |
| `payloadJson` | `payload_json` | `TEXT` | `NOT NULL` | Envelope JSON completo serializado |
| `status` | `status` | `VARCHAR(20)` | `NOT NULL`, Enum `OutboxStatus` (`PENDING`, `PUBLISHED`, `FAILED`) | Estado de publicação |
| `attempts` | `attempts` | `INTEGER` | `NOT NULL`, default `0` | Quantidade de tentativas de envio ao Kafka |
| `lastError` | `last_error` | `VARCHAR(500)` | Opcional | Último erro sanitizado de envio |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `publishedAt` | `published_at` | `TIMESTAMP WITH TIME ZONE` | Opcional | Timestamp UTC da publicação confirmada |

- Índice: `idx_outbox_status_created` (`status`, `created_at`).

---

## 2. Tabela `shedlock` (`scheduling_db` e `integration_db`)

| Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|
| `name` | `VARCHAR(64)` | `PRIMARY KEY` | Nome único da tarefa agendada |
| `lock_until` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Expiração máxima do lock |
| `locked_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Instante de aquisição do lock |
| `locked_by` | `VARCHAR(255)` | `NOT NULL` | Identificador da instância/host |

---

## 3. Scripts Flyway Versionados (`V1__init.sql` por Banco Isolado)

| Serviço | Banco | Migração | Tabelas e Restrições Principais |
|---|---|---|---|
| `iam-service` | `iam_db` | `iam-service/src/main/resources/db/migration/V1__init.sql` | `instrumentadores` (constraints únicas em `login`, `email`, `matricula`) |
| `equipment-service` | `equipment_db` | `equipment-service/src/main/resources/db/migration/V1__init.sql` | `filiais`, `departamentos`, `empresas_terceirizadas`, `instrumentos`, `parametro_metadado`, `parametro_valor`, `parametro_lista_valores` |
| `scheduling-service` | `scheduling_db` | `scheduling-service/src/main/resources/db/migration/V1__init.sql` | 7 tabelas de domínio/snapshots + `outbox_events` + `shedlock` + **índice único parcial** `uq_agendamento_aberto_instrumento` (`agendamentos_calibracao(instrumento_id) WHERE status NOT IN ('CONCLUIDO', 'CANCELADO')`) |
| `integration-service` | `integration_db` | `integration-service/src/main/resources/db/migration/V1__init.sql` | `integracoes_calibracao`, `mapeamentos_equipamento_externo`, `logs_integracao`, `eventos_processados`, `outbox_events`, `shedlock` |

---

## 4. Ordenação CQRS (`SnapshotSyncService`)
- Em todos os 4 métodos `handle*Event` (`Instrument`, `Department`, `Vendor`, `Technician`), se `payload.updatedAt` estiver presente e for anterior (`isBefore`) ao `snap.getUpdatedAt()` já persistido, a atualização do snapshot é ignorada (preservando o estado mais novo) e o `eventId` é registrado em `eventos_processados`.
