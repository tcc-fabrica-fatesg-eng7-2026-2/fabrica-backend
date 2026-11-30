# Quickstart: Hardening Arquitetural e Prontidão para Produção

**Feature**: `006-hardening-arquitetural-producao`

---

## 1. Executar Suíte Completa (Módulo Comum + 4 Microserviços)

```bash
cd /home/jose/Documentos/tcc_fabrica/fabrica-backend
mvn test -B
```

---

## 2. Validar Dockerfiles, Composes e Perfil `prod`

```bash
# Validar Docker Composes (base, dev e prod)
docker compose -f docker-compose.yml config -q
docker compose -f docker-compose.observability.dev.yml config -q
GRAFANA_ADMIN_USER=ops GRAFANA_ADMIN_PASSWORD=SenhaForteProducao123! \
  docker compose -f docker-compose.observability.prod.yml config -q

# Exemplo de execução em perfil prod (exige JWT_SECRET e DB_PASSWORD explícitos)
SPRING_PROFILES_ACTIVE=prod \
  DB_URL=jdbc:postgresql://localhost:5432/scheduling_db \
  DB_USER=fabrica \
  DB_PASSWORD=SenhaForteDb123! \
  JWT_SECRET=ChaveProducaoMinimo256BitsObrigatoriaSemFallback123456 \
  java -jar scheduling-service/target/scheduling-service-0.1.0-SNAPSHOT.jar
```

---

## 3. Cenários de Verificação

1. **Paginação unificada:** `GET /api/v1/integracoes/status` e `GET /api/v1/integracoes/logs` retornam `{"data": [...], "meta": {...}}`.
2. **RFC 7807 `500`:** qualquer exceção não tratada retorna `500` em `application/problem+json` e grava `log.error`.
3. **RBAC Operacional:** `POST /api/v1/monitoramento/executar` e `POST /api/v1/integracoes/sincronizar` retornam `403` para `INSTRUMENTADOR` e `200` para `ADMINISTRADOR`.
4. **Outbox & DLT:** comandos/eventos gravam `outbox_events` atomicamente; poison pills em consumidores Kafka são roteadas para `<topic>.DLT`.
5. **Ordem CQRS:** eventos `InstrumentUpdated` com `updatedAt` mais antigo não sobrescrevem snapshots mais novos.
6. **Eliminação de `N+1`:** `PainelVencimentoService`, `InstrumentoService`, `AgendamentoService` e `CertificadoService` paginam no banco e carregam associações em lote.
