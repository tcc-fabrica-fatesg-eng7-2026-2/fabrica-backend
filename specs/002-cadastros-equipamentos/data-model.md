# Data Model: 002-cadastros-equipamentos

**Feature**: `specs/002-cadastros-equipamentos/spec.md`  
**Service**: `equipment-service`  
**Database**: `equipment_db` (PostgreSQL em dev / H2 modo PostgreSQL em testes)

---

## 1. Entidade `Filial`

Tabela: `filiais`

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador único da filial |
| `nome` | `nome` | `VARCHAR(150)` | `NOT NULL`, tamanho 2..150 | Nome da unidade fabril (ex.: Fábrica Nerópolis) |
| `cnpj` | `cnpj` | `VARCHAR(14)` | `NOT NULL`, `UNIQUE`, 14 dígitos numéricos | CNPJ normalizado sem pontuação |
| `endereco` | `endereco` | `VARCHAR(255)` | Opcional (`NULL`), máx 255 | Endereço da unidade |
| `ativo` | `ativo` | `BOOLEAN` | `NOT NULL`, default `true` | Status ativo/inativo (soft delete) |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

---

## 2. Entidade `Departamento`

Tabela: `departamentos`

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador único do departamento/área |
| `filialId` | `filial_id` | `UUID` | `NOT NULL`, FK lógica/física para `filiais.id` | Filial à qual o departamento pertence |
| `nome` | `nome` | `VARCHAR(120)` | `NOT NULL`, tamanho 2..120, único por `filial_id` (case-insensitive) | Nome da área/setor (ex.: `LABORATÓRIO`, `ATOMATADOS`) |
| `codigo` | `codigo` | `VARCHAR(30)` | Opcional (`NULL`), máx 30 | Código interno opcional da área |
| `descricao` | `descricao` | `VARCHAR(500)` | Opcional (`NULL`), máx 500 | Descrição opcional do setor |
| `ativo` | `ativo` | `BOOLEAN` | `NOT NULL`, default `true` | Status ativo/inativo (soft delete) |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

- Constraint composta: `uk_departamentos_filial_nome` (`filial_id`, `nome_normalizado` ou `nome` normalizado em maiúsculas).

---

## 3. Entidade `EmpresaTerceirizada`

Tabela: `empresas_terceirizadas`

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador único da empresa terceirizada |
| `nome` | `nome` | `VARCHAR(180)` | `NOT NULL`, tamanho 2..180 | Razão social / nome fantasia (ex.: SUPORTY) |
| `cnpj` | `cnpj` | `VARCHAR(14)` | `NOT NULL`, `UNIQUE`, 14 dígitos numéricos | CNPJ normalizado sem pontuação |
| `emailContato` | `email_contato` | `VARCHAR(180)` | Opcional (`NULL`), formato e-mail válido | E-mail de contato comercial/técnico |
| `telefoneContato` | `telefone_contato` | `VARCHAR(30)` | Opcional (`NULL`), máx 30 | Telefone de contato |
| `codigoExterno` | `codigo_externo` | `VARCHAR(64)` | Opcional (`NULL`), máx 64 | Identificador auxiliar de integração externa (ex.: Metrika) |
| `ativo` | `ativo` | `BOOLEAN` | `NOT NULL`, default `true` | Status ativo/inativo (soft delete) |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

---

## 4. Entidade `Instrumento`

Tabela: `instrumentos`

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente | Identificador único do instrumento |
| `filialId` | `filial_id` | `UUID` | `NOT NULL` | Filial proprietária do instrumento |
| `departamentoId` | `departamento_id` | `UUID` | `NOT NULL` | Departamento/área ativa pertencente à mesma `filial_id` |
| `terceirizadaPadraoId` | `terceirizada_padrao_id` | `UUID` | Opcional (`NULL`) | Empresa terceirizada padrão (deve estar ativa quando informada) |
| `tag` | `tag` | `VARCHAR(60)` | `NOT NULL`, tamanho 2..60, única por `filial_id` (case-insensitive) | Etiqueta/TAG de identificação (ex.: `GAB-0016`, `TE-8530`) |
| `tagAnterior` | `tag_anterior` | `VARCHAR(60)` | Opcional (`NULL`), máx 60 | Etiqueta anterior (rastreabilidade de renomeação) |
| `corEtiqueta` | `cor_etiqueta` | `VARCHAR(30)` | Opcional (`NULL`), máx 30 | Cor/tipo da etiqueta (`VERMELHA`, `VERDE`, `BRANCA`, `PLAQUETA`) |
| `nome` | `nome` | `VARCHAR(180)` | `NOT NULL`, tamanho 2..180 | Tipo/nome do instrumento (ex.: `TERMÔMETRO DIGITAL`, `CALIBRE DE FURO`) |
| `localizacao` | `localizacao` | `VARCHAR(180)` | `NOT NULL`, tamanho 2..180 | Localização específica na área |
| `equipamentoAssociado` | `equipamento_associado` | `VARCHAR(180)` | Opcional (`NULL`), máx 180 | Equipamento/linha associada (coluna `EQUIPAMENTO` da planilha) |
| `descricao` | `descricao` | `VARCHAR(1000)` | Opcional (`NULL`), máx 1000 | Descrição técnica complementar |
| `rangeInicial` | `range_inicial` | `DOUBLE` | Opcional (`NULL`); se ambos informados, `<= rangeFinal` | Limite inferior do range do instrumento |
| `rangeFinal` | `range_final` | `DOUBLE` | Opcional (`NULL`); se ambos informados, `>= rangeInicial` | Limite superior do range do instrumento |
| `faixaUsoInicial` | `faixa_uso_inicial` | `DOUBLE` | Opcional (`NULL`); se ambos informados, `<= faixaUsoFinal` | Limite inferior da faixa de uso |
| `faixaUsoFinal` | `faixa_uso_final` | `DOUBLE` | Opcional (`NULL`); se ambos informados, `>= faixaUsoInicial` | Limite superior da faixa de uso |
| `unidadeMedida` | `unidade_medida` | `VARCHAR(30)` | `NOT NULL`, tamanho 1..30 | Unidade de medida (`mm`, `ºC`, `pH`, `mS/cm`, `bar`, etc.) |
| `classificacao` | `classificacao` | `VARCHAR(20)` | `NOT NULL`, Enum (`PCC`, `PPRO`, `NORMA`, `CONTROLE`) | Classificação regulatória da planilha `AN-NR-MAN-1001` |
| `equipamentoCritico` | `equipamento_critico` | `BOOLEAN` | `NOT NULL` | Indica se o instrumento é crítico para qualidade/segurança |
| `frequencia` | `frequencia` | `VARCHAR(20)` | `NOT NULL`, Enum (`SEMESTRAL`, `ANUAL`, `PERSONALIZADA`) | Frequência de calibração |
| `periodicidadeDias` | `periodicidade_dias` | `INTEGER` | `NOT NULL`, entre `1` e `3650` | Periodicidade em dias (`180` default para `SEMESTRAL`, `365` para `ANUAL`) |
| `numeroSap` | `numero_sap` | `VARCHAR(60)` | Opcional (`NULL`), máx 60 | Número de ativo/equipamento no ERP SAP |
| `numeroPlano` | `numero_plano` | `VARCHAR(60)` | Opcional (`NULL`), máx 60 | Código do plano de manutenção (ex.: `IRI-GAB0016`) |
| `agendamentoAutomatico` | `agendamento_automatico` | `BOOLEAN` | `NOT NULL`, default `false` | Se `true`, o agendador dispara a Saga sem aprovação manual prévia |
| `ativo` | `ativo` | `BOOLEAN` | `NOT NULL`, default `true` | Status ativo/inativo (soft delete) |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Timestamp UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Timestamp UTC de atualização |

- Constraint composta: `uk_instrumentos_filial_tag` (`filial_id`, `tag`) com normalização `trim().toUpperCase(Locale.ROOT)`.
- Índices: `idx_instrumentos_filial_depto` (`filial_id`, `departamento_id`, `ativo`), `idx_instrumentos_terceirizada` (`terceirizada_padrao_id`, `ativo`).

---

## 5. Entidades de Parâmetros Operacionais

### `ParametroMetadado` (`parametro_metadado`)
- `chave` (`idParametro`, `VARCHAR(80)`, PK): identificador único (ex.: `DIAS_ANTECEDENCIA_AVISO`, `TIPO_CERTIFICADO_PADRAO`).
- `descricao` (`VARCHAR(255)`, `NOT NULL`): descrição funcional do parâmetro.
- `porFilial` (`BOOLEAN`, `NOT NULL`): indica se aceita sobrescrita por filial.
- `tipoValor` (`VARCHAR(20)`, `NOT NULL`, Enum `TipoValor`: `NUMERO`, `LISTA`, `BOOLEAN`, `TEXTO`).

### `ParametroValor` (`parametro_valor`)
- `id` (`UUID`, PK)
- `parametro` (FK `id_parametro`, `NOT NULL`)
- `filialId` (`VARCHAR(64)`, `NOT NULL`, `"-1"` para global ou UUID string da filial)
- `valor` (`VARCHAR(255)`, `NOT NULL`)
- Constraint única: `uk_parametro_valor_chave_filial` (`id_parametro`, `filial_id`).

### `ParametroListaValores` (`parametro_lista_valores`)
- `id` (`UUID`, PK)
- `parametro` (FK `id_parametro`, `NOT NULL`)
- `valorPermitido` (`VARCHAR(100)`, `NOT NULL`)

---

## 6. Eventos de Domínio (Kafka)

Todos seguem o envelope canônico (`eventId`, `eventType`, `occurredAt`, `correlationId`, `schemaVersion = "1.0"`, `payload`):

| Tópico | Eventos | Chave Kafka |
|---|---|---|
| `equipment.instrument.events` | `InstrumentCreated`, `InstrumentUpdated`, `InstrumentDeactivated` | `instrumento.id` |
| `equipment.department.events` | `DepartmentCreated`, `DepartmentUpdated`, `DepartmentDeactivated` | `departamento.id` |
| `equipment.vendor.events` | `VendorCreated`, `VendorUpdated`, `VendorDeactivated` | `terceirizada.id` |
| `equipment.tenant.events` | `TenantCreated`, `TenantUpdated`, `TenantDeactivated` | `filial.id` |

Detalhes em [contracts/equipment-events.json](contracts/equipment-events.json).
