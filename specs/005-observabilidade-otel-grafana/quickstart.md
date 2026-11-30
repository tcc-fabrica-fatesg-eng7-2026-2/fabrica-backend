# Quickstart: Observabilidade Distribuída (OpenTelemetry + Grafana)

**Feature**: `005-observabilidade-otel-grafana`

---

## 1. Validação Sintática dos Composes (`dev` e `prod`)

```bash
cd /home/jose/Documentos/tcc_fabrica/fabrica-backend

# Validar compose de desenvolvimento
docker compose -f docker-compose.observability.dev.yml config -q

# Validar falha esperada em produção sem credenciais obrigatórias
docker compose -f docker-compose.observability.prod.yml config -q && echo "FALHA: deveria exigir credenciais" || echo "OK: credenciais obrigatórias exigidas"

# Validar compose de produção com variáveis preenchidas
GRAFANA_ADMIN_USER=ops_admin GRAFANA_ADMIN_PASSWORD=SenhaForteProducao123! \
  docker compose -f docker-compose.observability.prod.yml config -q
```

---

## 2. Subir Ambiente de Desenvolvimento Local

```bash
# 1. Infra base (PostgreSQL + Kafka)
docker compose up -d

# 2. Stack de observabilidade DEV (OTel Collector + Tempo + Prometheus + Loki + Grafana)
docker compose -f docker-compose.observability.dev.yml up -d
```

Acessos locais (`dev`):
- **Grafana:** `http://localhost:3000` (`admin` / `admin`) — datasources e dashboards já provisionados
- **Prometheus:** `http://localhost:9090`
- **OTel Collector OTLP HTTP:** `http://localhost:4318` | **gRPC:** `localhost:4317` | **zPages:** `http://localhost:55679/debug/tracez`

---

## 3. Subir Ambiente de Produção

```bash
cp .env.observability.prod.example .env.observability.prod
# Editar .env.observability.prod definindo GRAFANA_ADMIN_USER e GRAFANA_ADMIN_PASSWORD seguros

docker compose --env-file .env.observability.prod -f docker-compose.observability.prod.yml up -d
```

---

## 4. Executar Microserviços com Telemetria Ativa (Desenvolvimento)

```bash
export DEPLOYMENT_ENVIRONMENT=dev
export OTEL_EXPORTER_OTLP_ENDPOINT=http://localhost:4318
export OTEL_LOG_LEVEL_THRESHOLD=ERROR

mvn -pl iam-service spring-boot:run
mvn -pl equipment-service spring-boot:run
mvn -pl scheduling-service spring-boot:run
mvn -pl integration-service spring-boot:run
```

---

## 5. Checklist de Verificação Ponta a Ponta

1. **Traces HTTP + Kafka + Metrika:** disparar criação de instrumento (`equipment-service`) e aprovação de agendamento (`scheduling-service`) → abrir **Grafana → Explore → Tempo** e confirmar árvore única de `traceId` ligando HTTP → Kafka Producer → Kafka Consumer → Metrika HTTP.
2. **Métricas RED + Domínio:** abrir o dashboard **Fabrica Backend — Visão Geral (RED & JVM)** e **Saga Kafka, Polling Metrika & Erros Críticos** no Grafana → confirmar séries `http_server_requests_seconds` e `fabrica_*`.
3. **Logs Somente `ERROR`/`CRITICAL`:** abrir **Grafana → Explore → Loki** (`{service_name=~".+"}`) → confirmar `0` registros `INFO`/`WARN` e que uma falha forçada (ex.: Metrika fora do ar gerando `ERROR`) aparece imediatamente com link clicável de `trace_id` para o Tempo e sem exposição de tokens/senhas.
4. **Testes Automatizados:** executar `mvn test -B` na raiz do monorepo confirmando 100% de aprovação sem coletor externo ligado.
