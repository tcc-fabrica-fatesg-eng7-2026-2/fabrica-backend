# Quickstart & Validation Guide: 003-agendamento-certificados

Guia de validação da Spec `003-agendamento-certificados` (`scheduling-service`). Consulte [contracts/scheduling-openapi.yaml](contracts/scheduling-openapi.yaml) e [contracts/scheduling-events.json](contracts/scheduling-events.json).

## 1. Validação Automatizada (TDD — sem Docker)

Na raiz de `fabrica-backend`:

```bash
mvn -pl scheduling-service test
mvn test
```

**Resultado esperado:** Todos os testes de `iam-service`, `equipment-service` e `scheduling-service` passam (`0` falhas, `0` skips), incluindo `@EmbeddedKafka` cobrindo consumo de snapshots CQRS, emissão de `BookExternalCalibrationCommand`, consumo idempotente de `BookingSucceeded`/`BookingFailed`/`CertificateCollected` e emissão de `CalibrationConcluded`.

## 2. Validação Ponta a Ponta com Docker Compose

1. Subir PostgreSQL + Kafka + `iam-service` (`8081`) + `equipment-service` (`8082`) + `scheduling-service` (`8083`).
2. Cadastrar filial, departamento, terceirizada e instrumento no `equipment-service` → verificar que o instrumento aparece automaticamente em `GET http://localhost:8083/api/v1/painel/vencimentos`.
3. Definir cronograma via `PUT http://localhost:8083/api/v1/instrumentos/{id}/cronograma` com vencimento nos próximos 15 dias → confirmar `situacaoPrazo: "CALIBRAR"`.
4. Disparar `POST http://localhost:8083/api/v1/monitoramento/executar` → verificar abertura do agendamento (`PENDENTE_APROVACAO` ou `SOLICITACAO_ENVIADA`).
5. Aprovar via `POST /api/v1/agendamentos/{id}/aprovar` → confirmar comando `BookExternalCalibrationCommand` em `scheduling.calibration.commands`.
6. Após recepção de `CertificateCollected` (via `integration-service` na Spec `004`), validar o certificado via `POST /api/v1/certificados/{id}/validar` → confirmar `statusValidacao: "APROVADO"`, agendamento `CONCLUIDO`, recálculo de `dataProximaCalibracao` e evento `CalibrationConcluded` em `scheduling.calibration.events`.
