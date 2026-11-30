# Research & Technical Decisions: 004-integracao-terceirizada

**Date**: 2026-11-30  
**Feature**: `specs/004-integracao-terceirizada/spec.md`  
**Constitution**: `.specify/memory/constitution.md` (v1.0.0)

---

## 1. Cliente HTTP Nativo (`RestClient` Spring 6.1 / Spring Boot 3.2)

- **Decision**: Utilizar `org.springframework.web.client.RestClient` (nativo do `spring-boot-starter-web` em Spring Boot `3.2.0`) encapsulado exclusivamente em `MetrikaApiClient`, sem adicionar dependências externas (como Feign ou WebFlux).
- **Rationale**:
  - Mantém o serviço leve, síncrono/previsível em threads de polling e de consumo Kafka, e compatível nativamente com o `ObjectMapper` do Spring Boot.
  - Nos testes automatizados, o `MetrikaApiClient` será validado contra um servidor HTTP local real (`com.sun.net.httpserver.HttpServer` nativo do JDK 21) espelhando exatamente os contratos do `system-api-mock` (Metrika), testando cabeçalhos `Authorization: Bearer`, `Idempotency-Key`, reautenticação automática `401` e retentativas em `503`.
- **Alternatives considered**:
  - *Spring Cloud OpenFeign*: rejeitada por introduzir árvore adicional de dependências Spring Cloud sem necessidade para um único gateway ACL.

---

## 2. Alinhamento Exato aos Contratos do `system-api-mock` (Metrika)

- **Decision**: Mapear o `MetrikaApiClient` exatamente aos endpoints e payloads verificados nos routers do `system-api-mock/backend/app/routers/`:
  - **Login:** `POST /api/v1/auth/token` com `{"username": "...", "password": "..."}` (padrão seed Metrika: `667de2b4` / `calibre123`), armazenando `data.access_token` em cache `AtomicReference<String>` em memória (nunca persistido nem logado).
  - **Reautenticação transparente:** qualquer chamada que retorne `401 Unauthorized` invalida o token em cache, realiza novo login uma vez e repete a requisição automaticamente.
  - **Resolução de equipamento:**
    1. Consulta `MapeamentoEquipamentoExternoRepository` local (`instrumentoId`).
    2. Se ausente, pesquisa `GET /api/v1/equipamentos?q={tag}&page_size=20` procurando correspondência exata de `tag` (case-insensitive) em `data[]`.
    3. Se não encontrado no Metrika, cria via `POST /api/v1/equipamentos` com `cliente_id` (parsing numérico de `terceirizadaCodigoExterno` ou padrão configurável `1213`), `tipo_equipamento_id` (padrão `815`), `fabricante_id` (padrão `74`), `tag`, `local`, `periodicidade`, `tipo_periodicidade: "normal"`, `flag_controlado: true`, `classificacao: 30` (exigida pelo router `equipamentos.py` para equipamentos de cliente).
  - **Abertura de calibração:** `POST /api/v1/calibracoes` com header `Idempotency-Key: <agendamentoId>` e corpo `{"equipamento_id": <int>, "situacao": 10, "data_calibracao": "YYYY-MM-DD", "local": "...", "tipo_certificado": "Rastreado", "flag_externa": false}` → extrai `data.id` como `externalCalibrationId`.
  - **Polling de certificado:** `GET /api/v1/calibracoes/{externalCalibrationId}` → considera pronto somente quando `data.situacao == 99` **E** `data.certificado` não vazio; extrai `certificado`, `data_calibracao`, `data_certificado`, `conformidade` e `certificado_arquivo_url` (fallback `{baseUrl}/calibracoes/{id}/certificado`).
- **Rationale**:
  - 100% aderente ao mock real do projeto, viabilizando demonstração ao vivo integrando `fabrica-backend` + `system-api-mock` na banca do TCC.

---

## 3. Resiliência, Retries, DLQ e Sanitização de Logs (Constitution Princípio VI)

- **Decision**:
  - Implementar retentativas controladas (`integration.metrika.max-attempts=3`, `integration.metrika.retry-delay-ms=500` em dev / `10` em test) para falhas transitórias (HTTP `5xx` ou `ResourceAccessException` / timeout); erros de cliente `4xx` (exceto `401` que dispara reautenticação) falham imediatamente sem desperdiçar retentativas.
  - Em caso de falha definitiva na abertura de calibração:
    1. Atualiza `IntegracaoCalibracao` para `FALHA_ENVIO` com `ultimoErro` sanitizado (máx 500 chars, nunca contendo tokens/senhas).
    2. Persiste `LogIntegracao(sucesso=false)`.
    3. Publica `BookingFailed` em `integration.calibration.events` (para compensação no `scheduling-service`).
    4. Publica registro diagnóstico em `integration.calibration.dlq` (Dead-Letter Queue para auditoria operacional).
  - No ciclo de polling (`@Scheduled` + `POST /api/v1/integracoes/sincronizar`), cada `IntegracaoCalibracao` em `AGENDADA` é processada em bloco isolado (`try/catch`), garantindo que erro em um item não interrompa o lote.
- **Rationale**:
  - Cumpre integralmente o Princípio VI da Constitution (reautenticação, retries, idempotência, logs e DLQ).

---

## 4. Recepção de `CalibrationConcluded` (Ponto de Extensão ERP)

- **Decision**: Consumir `scheduling.calibration.events` (`CalibrationConcluded`) com controle de idempotência via `EventoProcessado` e registrar `LogIntegracao` com `tipoOperacao = ERP_EXPORT_AUDIT` e `sucesso = true` (resumo de número de certificado, TAG e decisão de validação), pronto para futura conexão ao ERP SAP sem alterar contratos nem os demais microserviços.
- **Rationale**:
  - Alinhado à ADR-002 e ao escopo v1 da Constitution.
