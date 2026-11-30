# Quickstart — Validação Spec 007 (API Gateway, Notificações e Fechamento do Fluxo)

## 1. Validação Automatizada (TDD — Todos os 7 Módulos)

```bash
cd fabrica-backend
mvn test -B
```

Módulos validados:
1. `fabrica-platform-common`
2. `iam-service`
3. `equipment-service` (incluindo importação `.xlsx`/`.csv` e evento `ParameterUpdated`)
4. `scheduling-service` (incluindo cancelamento externo, regra `APROVADO`/`REPROVADO`, `parametro_snapshots` e `CalibrationDueDetected`)
5. `integration-service` (incluindo proxy PDF autenticado e consumo de `CancelExternalCalibrationCommand`)
6. `notification-service` (SMTP + Webhook HTTP real + idempotência + DLT + API REST)
7. `api-gateway` (roteamento, JWT edge `401`, CORS, rate limit `429`, fallback `503` RFC 7807)

## 2. Validação dos Docker Composes

```bash
docker compose -f docker-compose.yml config -q
docker compose -f docker-compose.stack.yml config -q
docker compose -f docker-compose.observability.dev.yml config -q
GRAFANA_ADMIN_USER=admin GRAFANA_ADMIN_PASSWORD=secret \
  docker compose -f docker-compose.observability.prod.yml config -q
```

## 3. Demonstração Ponta a Ponta com 1 Comando (`docker-compose.stack.yml`)

```bash
docker compose -f docker-compose.stack.yml up --build -d
```

Serviços disponíveis:
- **API Gateway (ponto único):** `http://localhost:8080/api/v1/...`
- **Mailpit (Caixa de E-mails SMTP dev):** `http://localhost:8025`
- **Metrika Mock (Terceirizada):** `http://localhost:8000/docs`

### Fluxo Rápido via API Gateway (`http://localhost:8080`)

1. Login: `POST http://localhost:8080/api/v1/auth/login`
2. Importar planilha `AN-NR-MAN-1001`: `POST http://localhost:8080/api/v1/instrumentos/importacao` (`multipart/form-data`)
3. Ajustar antecedência dinâmica: `PUT http://localhost:8080/api/v1/parametros/DIAS_ANTECEDENCIA_AVISO`
4. Executar monitoramento: `POST http://localhost:8080/api/v1/monitoramento/executar` → verificar e-mail no Mailpit (`http://localhost:8025`)
5. Baixar PDF autenticado do certificado coletado: `GET http://localhost:8080/api/v1/integracoes/{agendamentoId}/certificado/pdf`
6. Validar certificado (`APROVADO` ou `REPROVADO` com `reagendarCorretiva: true`): `POST http://localhost:8080/api/v1/certificados/{id}/validar`
7. Consultar histórico de notificações: `GET http://localhost:8080/api/v1/notificacoes`
