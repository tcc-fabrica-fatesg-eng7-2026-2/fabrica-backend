# Quickstart & Validation Guide: 001-iam-instrumentadores

Este guia descreve como validar ponta a ponta o `iam-service` após a implementação das tarefas de `001-iam-instrumentadores`. Consulte os contratos detalhados em [contracts/iam-openapi.yaml](contracts/iam-openapi.yaml) e [contracts/iam-technician-events.json](contracts/iam-technician-events.json).

---

## 1. Pré-requisitos
- Java 21 (`java -version`)
- Maven 3.9+ (`mvn -version`)
- Docker e Docker Compose (apenas para execução em ambiente `dev` com PostgreSQL + Kafka)

---

## 2. Validação Automatizada (TDD — sem Docker)

Na raiz do repositório `fabrica-backend`:

```bash
mvn -pl iam-service test
```

**Resultado esperado:**
- Todos os testes unitários, de repositório (H2 modo PostgreSQL), de segurança JWT/RBAC/multi-filial (`MockMvc`), de validação RFC 7807 e de publicação de eventos (`@EmbeddedKafka`) passam com `0` falhas e `0` skips.

---

## 3. Validação Local com Infraestrutura Real (PostgreSQL + Kafka)

### 3.1 Subir infraestrutura compartilhada
```bash
docker compose up -d postgres kafka
```
Verificar que os bancos isolados (`iam_db`, `equipment_db`, `scheduling_db`, `integration_db`) foram criados e o Kafka está respondendo em `localhost:9092`.

### 3.2 Subir o `iam-service`
```bash
mvn -pl iam-service spring-boot:run
```

### 3.3 Cenários de Validação Ponta a Ponta (`curl`)

1. **Health Check público (US3 / FR-015):**
   ```bash
   curl -s http://localhost:8081/api/v1/health
   ```
   Esperado: `200 OK` com `{"status":"UP","service":"iam-service","timestamp":"..."}`.

2. **Login com conta admin inicial (US2 / FR-009 / FR-016):**
   ```bash
   TOKEN=$(curl -s -X POST http://localhost:8081/api/v1/auth/login \
     -H "Content-Type: application/json" \
     -d '{"login":"admin","senha":"admin123"}' | jq -r .accessToken)
   ```
   Esperado: `200 OK` retornando `accessToken`, `refreshToken`, `tokenType: "Bearer"` e `expiresInSeconds: 3600`.

3. **Consulta do perfil próprio (US3 / FR-014):**
   ```bash
   curl -s http://localhost:8081/api/v1/auth/me \
     -H "Authorization: Bearer $TOKEN"
   ```
   Esperado: `200 OK` com dados do `admin` e **sem** campos `senha` ou `senhaHash`.

4. **Cadastro de Instrumentador (US1 / FR-001, FR-017):**
   ```bash
   curl -s -X POST http://localhost:8081/api/v1/instrumentadores \
     -H "Authorization: Bearer $TOKEN" \
     -H "Content-Type: application/json" \
     -d '{
       "nome": "Carlos Eduardo Silva",
       "matricula": "INST-0042",
       "email": "carlos.silva@industria.com.br",
       "telefone": "(62) 99999-1234",
       "login": "carlos.silva",
       "senha": "senha123",
       "role": "INSTRUMENTADOR",
       "filialId": "filial-neropolis"
     }'
   ```
   Esperado: `201 Created`, evento `TechnicianCreated` visível no tópico Kafka `iam.technician.events` (sem senha).

5. **Validação de erro RFC 7807 por duplicidade (FR-002 / FR-018):**
   Reenviar o mesmo `POST` → Esperado `409 Conflict` com `Content-Type: application/problem+json`.

6. **Inativação lógica e bloqueio de acesso (US1 / US2 / FR-007 / FR-009):**
   Executar `DELETE /api/v1/instrumentadores/{id}` → Esperado `204 No Content`, evento `TechnicianDeactivated` publicado no Kafka, e tentativa subsequente de login ou uso de token de `carlos.silva` retornando `401 Unauthorized` (`application/problem+json`).
