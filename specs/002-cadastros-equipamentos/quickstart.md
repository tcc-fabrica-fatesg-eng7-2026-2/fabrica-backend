# Quickstart & Validation Guide: 002-cadastros-equipamentos

Guia de validação da Spec `002-cadastros-equipamentos` (`equipment-service`). Consulte [contracts/equipment-openapi.yaml](contracts/equipment-openapi.yaml) e [contracts/equipment-events.json](contracts/equipment-events.json) para os schemas completos.

## 1. Validação Automatizada (TDD — sem Docker)

Na raiz de `fabrica-backend`:

```bash
mvn -pl equipment-service test
mvn test
```

**Resultado esperado:** Todos os testes de `equipment-service` e `iam-service` passam (`0` falhas, `0` skips), incluindo testes de CRUD, integridade referencial, RBAC/multi-filial, parâmetros e `@EmbeddedKafka` nos 4 tópicos.

## 2. Validação Ponta a Ponta com Docker Compose

1. Subir PostgreSQL + Kafka e ambos os serviços (`iam-service` na `8081` e `equipment-service` na `8082`):
   ```bash
   docker compose up -d postgres kafka
   mvn -pl iam-service spring-boot:run
   mvn -pl equipment-service spring-boot:run
   ```
2. Verificar health público: `GET http://localhost:8082/api/v1/health` → `200 OK` (`service: "equipment-service"`).
3. Obter Bearer token via `POST http://localhost:8081/api/v1/auth/login` (`admin`/`admin123`).
4. Criar Filial (`POST /api/v1/filiais`) → Criar Departamento `LABORATÓRIO` (`POST /api/v1/departamentos`) → Criar Terceirizada `SUPORTY` (`POST /api/v1/terceirizadas`) → Criar Instrumento `GAB-0016` (`POST /api/v1/instrumentos` com `frequencia: "SEMESTRAL"` derivando `periodicidadeDias: 180`).
5. Confirmar filtragem em `GET /api/v1/instrumentos?departamentoId=...&classificacao=PCC&q=GAB-0016`.
6. Confirmar bloqueio `409 Conflict` (RFC 7807) ao tentar inativar o departamento `LABORATÓRIO` enquanto `GAB-0016` estiver ativo.
7. Configurar sobrescrita de `DIAS_ANTECEDENCIA_AVISO` via `PUT /api/v1/parametros/DIAS_ANTECEDENCIA_AVISO` e verificar precedência em `GET /api/v1/parametros?filialId=...`.
