# Research & Technical Decisions: 003-agendamento-certificados

**Date**: 2026-11-29  
**Feature**: `specs/003-agendamento-certificados/spec.md`  
**Constitution**: `.specify/memory/constitution.md` (v1.0.0)

---

## 1. Criação Limpa do Módulo `scheduling-service` no Monorepo

- **Decision**: Adicionar o novo submódulo `<module>scheduling-service</module>` ao `pom.xml` pai da raiz (`Spring Boot 3.2.0`, `Java 21`, porta `8083`, banco PostgreSQL isolado `scheduling_db`), seguindo integralmente a arquitetura em camadas e o padrão de segurança JWT stateless + RFC 7807 consolidados nas Specs `001` e `002`.
- **Rationale**:
  - Na branch `003-agendamento-certificados` (derivada de `002-cadastros-equipamentos`), o módulo `scheduling-service` inicia limpo sob SDD (enquanto o rascunho pré-SpecKit permanece preservado em `feature/scheduling-service` no commit `9f3aba5` para comparação empírica no TCC).
- **Alternatives considered**:
  - *Fazer cherry-pick das classes rascunho da `feature/scheduling-service`*: rejeitada porque o rascunho não seguia os contratos da Constitution nem os novos snapshots CQRS/certificados da Spec `003`.

---

## 2. Consumo de Eventos CQRS e Idempotência (`EventoProcessado`)

- **Decision**:
  - Configurar `spring-kafka` tanto como **produtor** (`KafkaTemplate<String, SchedulingEnvelope>`) quanto como **consumidor** (`@KafkaListener` com `StringDeserializer` + `ObjectMapper` explícito para desserialização resiliente de envelopes JSON de outros serviços sem acoplamento de classes Java compartilhadas!).
  - Tópicos consumidos (CQRS):
    - `equipment.instrument.events` → `InstrumentoSnapshot`
    - `equipment.department.events` → `DepartamentoSnapshot`
    - `equipment.vendor.events` → `TerceirizadaSnapshot`
    - `iam.technician.events` → `InstrumentadorSnapshot`
  - Tópico consumido (Saga):
    - `integration.calibration.events` → `BookingSucceeded`, `BookingFailed`, `CertificateCollected`
  - Tópicos produzidos (Saga & Fechamento):
    - `scheduling.calibration.commands` → `BookExternalCalibrationCommand`
    - `scheduling.calibration.events` → `CalibrationConcluded`
  - Controle de idempotência: tabela `eventos_processados` (`event_id` PK `UUID`). Antes de aplicar qualquer evento consumido, verifica-se `eventoProcessadoRepository.existsById(eventId)`; se já processado, ignora silenciosamente; se novo, processa e grava `EventoProcessado` dentro da mesma transação `@Transactional`.
- **Rationale**:
  - Usar `StringDeserializer` + `ObjectMapper` (em vez de `JsonDeserializer` acoplado a headers Java `__TypeId__`) elimina acoplamento binário entre microserviços — cada serviço evolui seus DTOs de evento de forma independente respeitando apenas o contrato JSON!
  - Persistir `EventoProcessado` na mesma transação do banco `scheduling_db` garante semântica *effectively-once* para todos os consumidores.
- **Alternatives considered**:
  - *Criar biblioteca Maven `common-events` compartilhada*: rejeitada por criar acoplamento de build/versionamento entre microserviços e desnecessária quando contratos JSON Schema são a fonte de verdade.

---

## 3. Máquina de Estados do `AgendamentoCalibracao` e Compensação da Saga

- **Decision**:
  - Estados oficiais (`StatusAgendamento`):
    - `PENDENTE_APROVACAO`
    - `SOLICITACAO_ENVIADA`
    - `AGENDADO_TERCEIRIZADA`
    - `AGUARDANDO_CERTIFICADO`
    - `AGUARDANDO_VALIDACAO`
    - `CONCLUIDO` (terminal)
    - `FALHA_INTEGRACAO` (estado compensado — permite `reenviar` → `SOLICITACAO_ENVIADA` ou `cancelar` → `CANCELADO`)
    - `CANCELADO` (terminal)
  - Agendamentos considerados **abertos** (bloqueiam abertura de outro agendamento para o mesmo instrumento): todos exceto `CONCLUIDO` e `CANCELADO`.
  - Transições válidas encapsuladas no domínio/serviço com rejeição explícita (`409 Conflict` RFC 7807) em qualquer transição ilegal.
- **Rationale**:
  - Reflete fielmente tanto a Saga distribuída (envio → confirmação/falha → coleta) quanto o processo industrial da planilha `AN-NR-MAN-1001` (aprovação → aguardando certificado → validação técnica → concluído).

---

## 4. Rotina Periódica de Monitoramento (`@Scheduled`) e Execução Sob Demanda

- **Decision**:
  - Implementar `VencimentoMonitorService.executarMonitoramento()` acionado automaticamente por `@Scheduled(cron = "${scheduling.monitor.cron:0 0 6 * * *}")` (desabilitável em testes via `scheduling.monitor.enabled=false`) e também exposto via endpoint autenticado `POST /api/v1/monitoramento/executar` (permitindo execução imediata e determinística na banca do TCC e em testes!).
  - Janela padrão configurável em `scheduling.monitor.dias-antecedencia: 30`.
  - Classificação dinâmica (`SituacaoPrazo`):
    - `dataProximaCalibracao == null` → `SEM_CRONOGRAMA`
    - `dataProximaCalibracao < hoje` → `ATRASADO`
    - `hoje <= dataProximaCalibracao <= hoje + diasAntecedencia` → `CALIBRAR`
    - `dataProximaCalibracao > hoje + diasAntecedencia` → `NO_PRAZO`
- **Rationale**:
  - Atende exatamente aos status da planilha `AN-NR-MAN-1001` (`NO PRAZO`, `CALIBRAR`, `ATRASADO`) e ao objetivo específico do Plano do TCC.

---

## 5. Encadeamento de Certificados e Validação Técnica Imutável

- **Decision**:
  - Ao consumir `CertificateCollected`, localizar o agendamento pelo `agendamentoId` (verificando estado válido: `AGENDADO_TERCEIRIZADA`, `AGUARDANDO_CERTIFICADO` ou `SOLICITACAO_ENVIADA` caso a confirmação e o certificado cheguem fora de ordem), preencher `numeroCertificadoAnterior = snapshot.getUltimoNumeroCertificado()`, criar `CertificadoCalibracao` em `AGUARDANDO_VALIDACAO`, atualizar `snapshot.dataUltimaCalibracao = dataCalibracao`, `snapshot.dataProximaCalibracao = dataCalibracao.plusDays(periodicidadeDias)` e `snapshot.ultimoNumeroCertificado = numeroCertificado`, e mover agendamento para `AGUARDANDO_VALIDACAO`.
  - No endpoint `POST /api/v1/certificados/{id}/validar`, aceitar apenas parecer `APROVADO` ou `REPROVADO` quando o certificado estiver em `AGUARDANDO_VALIDACAO`; gravar `validadoPorInstrumentadorId`, `validadoPorNome` (resolvido de `InstrumentadorSnapshot` ou fallback para `actor.login()`), `validadoEm = Instant.now()`, encerrar agendamento em `CONCLUIDO` e publicar `CalibrationConcluded` no tópico `scheduling.calibration.events` após commit (`AFTER_COMMIT`).
- **Rationale**:
  - Preserva 100% da rastreabilidade metrológica da planilha `AN-NR-MAN-1001` com imutabilidade pós-validação.
