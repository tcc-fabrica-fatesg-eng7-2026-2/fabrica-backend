# Data Model: 001-iam-instrumentadores

**Feature**: `specs/001-iam-instrumentadores/spec.md`  
**Service**: `iam-service`  
**Database**: `iam_db` (PostgreSQL em dev / H2 modo PostgreSQL em testes)

---

## 1. Entidade Principal: `Instrumentador`

Tabela: `instrumentadores`

| Campo (Java) | Coluna (SQL) | Tipo | Restrições | Descrição |
|---|---|---|---|---|
| `id` | `id` | `UUID` | PK, gerado automaticamente (`UUID`) | Identificador único do instrumentador/usuário |
| `nome` | `nome` | `VARCHAR(150)` | `NOT NULL`, tamanho 2..150 | Nome completo do instrumentador |
| `matricula` | `matricula` | `VARCHAR(40)` | `NOT NULL`, `UNIQUE`, tamanho 2..40 | Matrícula funcional única na organização |
| `email` | `email` | `VARCHAR(180)` | `NOT NULL`, `UNIQUE`, normalizado lowercase | E-mail corporativo (formato válido) |
| `telefone` | `telefone` | `VARCHAR(30)` | Opcional (`NULL`), máx 30 | Telefone/ramal de contato |
| `login` | `login` | `VARCHAR(80)` | `NOT NULL`, `UNIQUE`, normalizado lowercase, tamanho 3..80 | Credencial de acesso ao sistema |
| `senhaHash` | `senha_hash` | `VARCHAR(255)` | `NOT NULL`, nunca exposto em DTOs/logs/eventos | Hash BCrypt da senha |
| `role` | `role` | `VARCHAR(30)` | `NOT NULL`, Enum (`ADMINISTRADOR`, `INSTRUMENTADOR`) | Perfil de autorização RBAC |
| `filialId` | `filial_id` | `VARCHAR(64)` | `NOT NULL` | ID lógico da filial vinculada (`"-1"` exclusivo para `ADMINISTRADOR` global) |
| `ativo` | `ativo` | `BOOLEAN` | `NOT NULL`, default `true` | Indicador de status ativo/inativo (soft delete) |
| `createdAt` | `created_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL`, imutável | Data/hora UTC de criação |
| `updatedAt` | `updated_at` | `TIMESTAMP WITH TIME ZONE` | `NOT NULL` | Data/hora UTC da última atualização |

### Índices Recomendados
- `uk_instrumentadores_login` (`UNIQUE` em `login`)
- `uk_instrumentadores_email` (`UNIQUE` em `email`)
- `uk_instrumentadores_matricula` (`UNIQUE` em `matricula`)
- `idx_instrumentadores_filial_ativo` (`filial_id`, `ativo`) — otimiza listagens filtradas por filial e status

---

## 2. Enumerações

### `Role`
- `ADMINISTRADOR`: Pode gerenciar instrumentadores (criar, listar, consultar, atualizar, inativar) no escopo da sua filial — ou de qualquer filial caso `filialId == "-1"`.
- `INSTRUMENTADOR`: Pode consultar o próprio perfil (`/api/v1/auth/me`) e listar/consultar instrumentadores ativos da própria filial.

---

## 3. Regras de Validação e Invariantes de Domínio

1. **Unicidade Global (FR-002):**
   - `login` (normalizado em minúsculas + `trim`) não pode colidir com nenhum registro existente (ativo ou inativo).
   - `email` (normalizado em minúsculas + `trim`) não pode colidir com nenhum registro existente.
   - `matricula` (`trim`) não pode colidir com nenhum registro existente.
2. **Política de Senha (FR-003, FR-011):**
   - Mínimo de 6 caracteres em criação ou redefinição explícita de senha.
   - Sempre codificada via `BCryptPasswordEncoder` antes da persistência.
3. **Escopo Multi-Filial (FR-013):**
   - `filialId == "-1"` só é permitido quando `role == ADMINISTRADOR`. Um `INSTRUMENTADOR` MUST possuir um `filialId` concreto (diferente de `"-1"` e não vazio).
   - Um `ADMINISTRADOR` local (`filialId != "-1"`) só pode criar, visualizar, editar ou inativar registros cujo `filialId` seja igual ao seu próprio `filialId`, e não pode promover ninguém para `filialId == "-1"`.
4. **Inativação Lógica e Proteção de Continuidade (FR-007, FR-008):**
   - Nenhuma exclusão física (`DELETE` SQL) é executada pela API.
   - Um administrador não pode inativar a si mesmo (`target.id == actor.id` → erro de regra de negócio `409 Conflict`).
   - Se o alvo for `ADMINISTRADOR` e `ativo == true`, e a contagem de administradores ativos no sistema for `<= 1`, a inativação (ou rebaixamento de perfil para `INSTRUMENTADOR`) MUST ser bloqueada (`409 Conflict`).
5. **Seed Inicial (FR-016):**
   - Na inicialização do `iam-service`, se não existir nenhum registro com `role == ADMINISTRADOR`, criar automaticamente o administrador padrão (`login: "admin"`, `nome: "Administrador do Sistema"`, `matricula: "ADM-0001"`, `email: "admin@fabrica.local"`, `role: ADMINISTRADOR`, `filialId: "-1"`, `ativo: true`, senha configurável por propriedade com padrão `"admin123"` em dev/testes — mantendo senha mínima >= 6 caracteres conforme FR-003!).
   - *Nota*: o seed legado usava senha `"admin"` (5 caracteres); ajustamos para `"admin123"` para aderir integralmente ao FR-003 (mínimo de 6 caracteres) desde o seed inicial.

---

## 4. Transições de Estado

```text
[Novo Cadastro] --(criação validada)--> ATIVO (ativo = true)
                                          │
                                          ├──(edição cadastral / redefinição de senha)--> ATIVO
                                          │
                                          └──(inativação lógica: ator != alvo && adminsAtivos > 1)--> INATIVO (ativo = false)
                                                                                                         │
                                                                                                         └──(reativação via PATCH ativo=true por ADMIN)--> ATIVO
```

---

## 5. Eventos de Domínio (Kafka — Tópico `iam.technician.events`)

Estrutura publicada após commit transacional (`@TransactionalEventListener(phase = AFTER_COMMIT)`):

| Operação | `eventType` | Chave Kafka |
|---|---|---|
| Criação (`POST /api/v1/instrumentadores`) | `TechnicianCreated` | `instrumentador.id` |
| Atualização (`PATCH /api/v1/instrumentadores/{id}`) | `TechnicianUpdated` | `instrumentador.id` |
| Inativação (`DELETE /api/v1/instrumentadores/{id}` ou `PATCH` com `ativo=false`) | `TechnicianDeactivated` | `instrumentador.id` |

Detalhes completos do schema JSON encontram-se em [contracts/iam-technician-events.json](contracts/iam-technician-events.json).
