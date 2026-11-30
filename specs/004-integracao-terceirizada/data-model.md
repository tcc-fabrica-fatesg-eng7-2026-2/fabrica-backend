# Data Model: 004-integracao-terceirizada

**Feature**: `specs/004-integracao-terceirizada/spec.md`  
**Service**: `integration-service`  
**Database**: `integration_db` (PostgreSQL em dev / H2 modo PostgreSQL em testes)

---

## 1. Entidade `IntegracaoCalibracao` (`integracoes_calibracao`)

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador do registro de integração |
| `agendamentoId` | `agendamento_id` | `UUID` | `NOT NULL`, `UNIQUE` | Vínculo 1:1 com o agendamento do `scheduling-service` |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial (isolamento multi-tenant) |
| `instrumentoId` | `instrumento_id` | `UUID` | `NOT NULL` | Instrumento interno |
| `instrumentoTag` | `instrumento_tag` | `VARCHAR(60)` | `NOT NULL` | TAG do instrumento |
| `externalEquipmentId` | `external_equipment_id` | `VARCHAR(80)` | Opcional | ID do equipamento no Metrika |
| `externalCalibrationId` | `external_calibration_id` | `VARCHAR(80)` | Opcional | ID da calibração no Metrika |
| `status` | `status` | `VARCHAR(30)` | `NOT NULL`, Enum `StatusIntegracao` (`PENDENTE`, `AGENDADA`, `CERTIFICADO_COLETADO`, `FALHA_ENVIO`) | Estado atual da integração |
| `tentativas` | `tentativas` | `INTEGER` | `NOT NULL`, default `0` | Quantidade acumulada de tentativas de abertura |
| `ultimoErro` | `ultimo_erro` | `VARCHAR(500)` | Opcional | Mensagem sanitizada do último erro |
| `numeroCertificadoColetado` | `numero_certificado_coletado` | `VARCHAR(80)` | Opcional | Número do certificado coletado no Metrika |
| `ultimaConsultaEm` | `ultima_consulta_em` | `TIMESTAMP WITH TIME ZONE` | Opcional | Último instante em que o polling consultou o Metrika |
| `coletadoEm` | `coletado_em` | `TIMESTAMP WITH TIME ZONE` | Opcional | Instante em que o certificado foi coletado |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

- Índices: `idx_integ_status` (`status`), `idx_integ_filial_status` (`filial_id`, `status`).

---

## 2. Entidade `MapeamentoEquipamentoExterno` (`mapeamentos_equipamento_externo`)

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `instrumentoId` | `instrumento_id` | `UUID` | PK | Identificador do instrumento interno |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial proprietária |
| `tag` | `tag` | `VARCHAR(60)` | `NOT NULL` | TAG do instrumento |
| `externalEquipmentId` | `external_equipment_id` | `VARCHAR(80)` | `NOT NULL` | ID correspondente no Metrika |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC da última atualização |

---

## 3. Entidade `LogIntegracao` (`logs_integracao`)

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador do log |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial associada |
| `agendamentoId` | `agendamento_id` | `UUID` | Opcional | Agendamento relacionado |
| `tipoOperacao` | `tipo_operacao` | `VARCHAR(40)` | `NOT NULL`, Enum `TipoOperacaoIntegracao` (`BOOKING_SENT`, `BOOKING_FAILED`, `POLLING_CHECK`, `CERTIFICATE_COLLECTED`, `POLLING_ERROR`, `ERP_EXPORT_AUDIT`) | Tipo da operação auditada |
| `sucesso` | `sucesso` | `BOOLEAN` | `NOT NULL` | Indica sucesso ou falha |
| `codigoStatusExterno` | `codigo_status_externo` | `INTEGER` | Opcional | Código HTTP retornado pela API externa (quando aplicável) |
| `mensagem` | `mensagem` | `VARCHAR(1000)` | `NOT NULL` | Resumo sanitizado (nunca contém senhas/tokens) |
| `ocorridoEm` | `ocorrido_em` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC da ocorrência |

---

## 4. Entidade `EventoProcessado` (`eventos_processados`)
- `eventId` (`UUID`, PK)
- `eventType` (`VARCHAR(60)`, `NOT NULL`)
- `processedAt` (`TIMESTAMP WITH TIME ZONE`, `NOT NULL`)

---

## 5. Transições de Estado (`StatusIntegracao`)

```text
[BookExternalCalibrationCommand] ──► PENDENTE ──(sucesso Metrika)──► AGENDADA ──(polling: situacao=99 + certificado)──► CERTIFICADO_COLETADO
                                        │
                                        └──(falha definitiva + DLQ)──► FALHA_ENVIO ──(reenvio comando)──► AGENDADA | FALHA_ENVIO
```
