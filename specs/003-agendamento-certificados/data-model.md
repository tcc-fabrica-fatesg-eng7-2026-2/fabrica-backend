# Data Model: 003-agendamento-certificados

**Feature**: `specs/003-agendamento-certificados/spec.md`  
**Service**: `scheduling-service`  
**Database**: `scheduling_db` (PostgreSQL em dev / H2 modo PostgreSQL em testes)

---

## 1. Snapshots CQRS (Read Models Locais)

### `InstrumentoSnapshot` (`instrumento_snapshots`)
| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK (mesmo ID do `equipment-service`) | Identificador do instrumento |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial proprietária |
| `departamentoId` | `departamento_id` | `UUID` | `NOT NULL` | Departamento/área |
| `departamentoNome` | `departamento_nome` | `VARCHAR(120)` | Opcional | Nome denormalizado do departamento |
| `terceirizadaPadraoId` | `terceirizada_padrao_id` | `UUID` | Opcional | Empresa terceirizada padrão |
| `tag` | `tag` | `VARCHAR(60)` | `NOT NULL` | TAG do instrumento |
| `nome` | `nome` | `VARCHAR(180)` | `NOT NULL` | Nome/tipo do instrumento |
| `localizacao` | `localizacao` | `VARCHAR(180)` | Opcional | Localização física |
| `unidadeMedida` | `unidade_medida` | `VARCHAR(30)` | Opcional | Unidade de medida |
| `classificacao` | `classificacao` | `VARCHAR(20)` | Opcional | `PCC`/`PPRO`/`NORMA`/`CONTROLE` |
| `equipamentoCritico` | `equipamento_critico` | `BOOLEAN` | `NOT NULL`, default `false` | Indicador de criticidade |
| `frequencia` | `frequencia` | `VARCHAR(20)` | Opcional | `SEMESTRAL`/`ANUAL`/`PERSONALIZADA` |
| `periodicidadeDias` | `periodicidade_dias` | `INTEGER` | `NOT NULL`, default `365` | Periodicidade em dias |
| `agendamentoAutomatico` | `agendamento_automatico` | `BOOLEAN` | `NOT NULL`, default `false` | Flag de disparo automático |
| `ativo` | `ativo` | `BOOLEAN` | `NOT NULL`, default `true` | Status ativo no cadastro |
| `dataUltimaCalibracao` | `data_ultima_calibracao` | `DATE` | Opcional (`NULL`) | Data da última calibração realizada |
| `dataProximaCalibracao` | `data_proxima_calibracao` | `DATE` | Opcional (`NULL`) | Próxima data prevista de calibração |
| `ultimoNumeroCertificado` | `ultimo_numero_certificado` | `VARCHAR(80)` | Opcional (`NULL`) | Último número de certificado registrado |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Última sincronização/atualização |

### `DepartamentoSnapshot` (`departamento_snapshots`)
- `id` (`UUID`, PK), `filialId` (`UUID`, `NOT NULL`), `nome` (`VARCHAR(120)`, `NOT NULL`), `ativo` (`BOOLEAN`, `NOT NULL`), `updatedAt` (`TIMESTAMP WITH TIME ZONE`, `NOT NULL`).

### `TerceirizadaSnapshot` (`terceirizada_snapshots`)
- `id` (`UUID`, PK), `nome` (`VARCHAR(180)`, `NOT NULL`), `cnpj` (`VARCHAR(14)`), `codigoExterno` (`VARCHAR(64)`), `ativo` (`BOOLEAN`, `NOT NULL`), `updatedAt` (`TIMESTAMP WITH TIME ZONE`, `NOT NULL`).

### `InstrumentadorSnapshot` (`instrumentador_snapshots`)
- `id` (`UUID`, PK), `nome` (`VARCHAR(150)`, `NOT NULL`), `matricula` (`VARCHAR(40)`), `email` (`VARCHAR(180)`), `login` (`VARCHAR(80)`, `NOT NULL`), `role` (`VARCHAR(30)`, `NOT NULL`), `filialId` (`VARCHAR(64)`, `NOT NULL`), `ativo` (`BOOLEAN`, `NOT NULL`), `updatedAt` (`TIMESTAMP WITH TIME ZONE`, `NOT NULL`).

---

## 2. Entidade `AgendamentoCalibracao` (`agendamentos_calibracao`)

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador do agendamento |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial (isolamento multi-tenant) |
| `instrumentoId` | `instrumento_id` | `UUID` | `NOT NULL` | Referência ao instrumento |
| `terceirizadaId` | `terceirizada_id` | `UUID` | Opcional em `PENDENTE_APROVACAO`; obrigatório ao enviar | Empresa terceirizada responsável |
| `tipoOrigem` | `tipo_origem` | `VARCHAR(20)` | `NOT NULL`, Enum (`AUTOMATICO`, `MANUAL`) | Origem da criação |
| `status` | `status` | `VARCHAR(30)` | `NOT NULL`, Enum `StatusAgendamento` | Estado atual na máquina de estados |
| `dataPrevista` | `data_prevista` | `DATE` | `NOT NULL` | Data prevista/alvo da calibração |
| `aprovadoPorInstrumentadorId` | `aprovado_por_instrumentador_id` | `UUID` | Opcional | ID do aprovador (quando manual/aprovado) |
| `aprovadoEm` | `aprovado_em` | `TIMESTAMP WITH TIME ZONE` | Opcional | Momento da aprovação |
| `externalCalibrationId` | `external_calibration_id` | `VARCHAR(80)` | Opcional | ID da calibração no sistema terceirizado (Metrika) |
| `externalEquipmentId` | `external_equipment_id` | `VARCHAR(80)` | Opcional | ID do equipamento no sistema terceirizado |
| `motivoFalha` | `motivo_falha` | `VARCHAR(500)` | Opcional | Detalhe de erro em `FALHA_INTEGRACAO` |
| `motivoCancelamento` | `motivo_cancelamento` | `VARCHAR(500)` | Opcional | Justificativa de cancelamento |
| `observacao` | `observacao` | `VARCHAR(1000)` | Opcional | Observações operacionais |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

- Índices: `idx_agendamentos_filial_status` (`filial_id`, `status`), `idx_agendamentos_instrumento_status` (`instrumento_id`, `status`).

---

## 3. Entidade `CertificadoCalibracao` (`certificados_calibracao`)

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador do certificado |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial (isolamento multi-tenant) |
| `agendamentoId` | `agendamento_id` | `UUID` | `NOT NULL`, `UNIQUE` | Vínculo 1:1 com o agendamento |
| `instrumentoId` | `instrumento_id` | `UUID` | `NOT NULL` | Instrumento calibrado |
| `numeroCertificado` | `numero_certificado` | `VARCHAR(80)` | `NOT NULL` | Número do certificado emitido pela terceirizada |
| `numeroCertificadoAnterior` | `numero_certificado_anterior` | `VARCHAR(80)` | Opcional | Número do certificado anterior do instrumento |
| `dataCalibracao` | `data_calibracao` | `DATE` | `NOT NULL` | Data efetiva da calibração |
| `dataEmissaoCertificado` | `data_emissao_certificado` | `DATE` | Opcional | Data de emissão do certificado |
| `conformidadeExterna` | `conformidade_externa` | `VARCHAR(60)` | Opcional | Conformidade reportada pela terceirizada |
| `urlPdfExterno` | `url_pdf_externo` | `VARCHAR(500)` | Opcional | URL de referência do PDF no sistema terceirizado |
| `erroMaximoEncontrado` | `erro_maximo_encontrado` | `DOUBLE` | Opcional | Erro máximo encontrado (planilha `AN-NR-MAN-1001`) |
| `pontoMaiorErro` | `ponto_maior_erro` | `VARCHAR(80)` | Opcional | Ponto onde ocorreu o maior erro |
| `erro` | `erro` | `DOUBLE` | Opcional | Valor de erro registrado |
| `erroMaximoAceitavel` | `erro_maximo_aceitavel` | `DOUBLE` | Opcional | Tolerância / erro máximo aceitável |
| `unidadeMedida` | `unidade_medida` | `VARCHAR(30)` | Opcional | Unidade das medições de erro |
| `requerCorrecao` | `requer_correcao` | `BOOLEAN` | Opcional | Indica se o instrumento exige correção |
| `statusValidacao` | `status_validacao` | `VARCHAR(30)` | `NOT NULL`, Enum (`AGUARDANDO_VALIDACAO`, `APROVADO`, `REPROVADO`) | Situação da validação técnica |
| `validadoPorInstrumentadorId` | `validado_por_instrumentador_id` | `UUID` | Opcional | ID do responsável pela validação |
| `validadoPorNome` | `validado_por_nome` | `VARCHAR(150)` | Opcional | Nome do responsável pela validação |
| `validadoEm` | `validado_em` | `TIMESTAMP WITH TIME ZONE` | Opcional | Momento da validação técnica |
| `observacao` | `observacao` | `VARCHAR(1000)` | Opcional | Observação técnica |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

---

## 4. Entidade `EventoProcessado` (`eventos_processados`)
- `eventId` (`UUID`, PK): identificador do evento já processado para garantir idempotência.
- `eventType` (`VARCHAR(60)`, `NOT NULL`).
- `processedAt` (`TIMESTAMP WITH TIME ZONE`, `NOT NULL`).

---

## 5. Máquina de Estados (`StatusAgendamento`)

```text
[Monitor / Manual] ──► PENDENTE_APROVACAO ──(aprovar)──► SOLICITACAO_ENVIADA
        │                                                       │
        └──(auto com terceirizada)──────────────────────────────┤
                                                                ├──(BookingSucceeded)──► AGENDADO_TERCEIRIZADA
                                                                │                               │
                                                                │                       (CertificateCollected)
                                                                │                               ▼
                                                                │                       AGUARDANDO_VALIDACAO
                                                                │                               │
                                                                │                     (validar certificado)
                                                                │                               ▼
                                                                │                           CONCLUIDO
                                                                │
                                                                └──(BookingFailed)──► FALHA_INTEGRACAO ──(reenviar)──► SOLICITACAO_ENVIADA

(Qualquer estado não terminal: PENDENTE_APROVACAO, SOLICITACAO_ENVIADA, AGENDADO_TERCEIRIZADA, AGUARDANDO_CERTIFICADO, FALHA_INTEGRACAO) ──(cancelar)──► CANCELADO
```
