# Quickstart & Validation Guide: 004-integracao-terceirizada

Guia de validação da Spec `004-integracao-terceirizada` (`integration-service`) isoladamente e integrado aos 4 microserviços + `system-api-mock` (Metrika).

## 1. Validação Automatizada (TDD — sem Docker e sem Python rodando)

Na raiz de `fabrica-backend`:

```bash
mvn -pl integration-service test
mvn test
```

**Resultado esperado:** Todos os testes dos **4 microserviços** (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) passam com `0` falhas e `0` skips, incluindo testes HTTP reais contra simulador Metrika embarcado + `@EmbeddedKafka` (reautenticação `401`, retry `503`, DLQ, polling com isolamento de falhas e consumo idempotente de `CalibrationConcluded`).

## 2. Demonstração Ponta a Ponta Completa (Banca do TCC)

1. Subir PostgreSQL + Kafka (`fabrica-backend`):
   ```bash
   docker compose up -d postgres kafka
   ```
2. Subir o mock da terceirizada (`system-api-mock/backend` na porta `8000`):
   ```bash
   uvicorn app.main:app --host 0.0.0.0 --port 8000
   ```
3. Subir os 4 microserviços Java (`8081` `iam-service`, `8082` `equipment-service`, `8083` `scheduling-service`, `8084` `integration-service`).
4. Cadastrar Filial, Departamento, Terceirizada (`codigoExterno: "1213"`) e Instrumento (`equipment-service`) → definir cronograma próximo do vencimento (`scheduling-service`) → disparar monitoramento ou aprovar agendamento.
5. Verificar criação automática no Metrika (`GET http://localhost:8000/api/v1/calibracoes`) e status `AGENDADA` em `GET http://localhost:8084/api/v1/integracoes/status`.
6. Simular emissão do certificado no Metrika (`PATCH http://localhost:8000/api/v1/calibracoes/{id}` com `situacao: 99`, `certificado: "2026-99001"`, `data_certificado: "2026-11-30"`).
7. Disparar `POST http://localhost:8084/api/v1/integracoes/sincronizar` → verificar coleta automática (`CERTIFICADO_COLETADO`), chegada no `scheduling-service` (`AGUARDANDO_VALIDACAO`) e validação técnica final (`CONCLUIDO` + log `ERP_EXPORT_AUDIT`).
