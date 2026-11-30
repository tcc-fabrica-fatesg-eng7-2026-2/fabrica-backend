# Feature Specification: Fechamento do Fluxo de Calibração, API Gateway e Notificações Externas

**Feature Branch**: `007-gateway-notificacoes-fechamento-fluxo`

**Created**: 2026-11-30

**Status**: Draft

**Input**: User description: "Por favor crie o Spec 007 levando em consideração os itens práticos 1, 2, 3, 4 e 5 (proxy autenticado do PDF do certificado, propagação de cancelamento à terceirizada, rigor metrológico na reprovação de certificado, sincronização dinâmica do parâmetro DIAS_ANTECEDENCIA_AVISO, importação da planilha AN-NR-MAN-1001 e docker-compose de stack completa). Também inclua no plano a criação do projeto do API Gateway e notificações por e-mail/mensageria externa."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Proxy Autenticado de Download do PDF do Certificado (Priority: P1) 🎯 MVP

Instrumentadores e auditores precisam baixar o arquivo PDF do certificado metrológico diretamente pela plataforma interna sem precisar possuir credenciais do sistema da empresa terceirizada (Metrika) nem expor tokens externos no navegador.

**Why this priority**: A rota de download do certificado no Metrika (`GET /api/v1/calibracoes/{id}/certificado`) exige autenticação própria da terceirizada; sem proxy autenticado na camada de integração, o link do certificado retorna `401 Unauthorized` para o usuário final.

**Independent Test**: Solicitar o download do PDF de um certificado coletado autenticado com JWT da plataforma interna, verificando: (1) validação de escopo `filialId`, (2) busca autenticada do PDF no Metrika (incluindo reautenticação transparente em `401` externo), (3) resposta `200 OK` com `Content-Type: application/pdf` e cabeçalho `Content-Disposition`, e (4) bloqueio `403 Forbidden` para filial não autorizada.

**Acceptance Scenarios**:

1. **Given** uma calibração com certificado já coletado para uma filial autorizada ao usuário autenticado, **When** o usuário solicita o download do PDF do certificado, **Then** o sistema baixa os bytes PDF de forma autenticada junto à terceirizada, registra auditoria de download e retorna `200 OK` com `Content-Type: application/pdf` e `Content-Disposition: attachment`.
2. **Given** um usuário vinculado à Filial A tentando baixar o PDF de um agendamento da Filial B, **When** solicita o download, **Then** o sistema bloqueia o acesso com `403 Forbidden` em formato RFC 7807 sem consultar a terceirizada.
3. **Given** um agendamento que ainda não possui calibração externa ou certificado disponível, **When** o usuário solicita o download do PDF, **Then** o sistema retorna `404 Not Found` ou `409 Conflict` em RFC 7807 explicando a indisponibilidade.

---

### User Story 2 - Propagação de Cancelamento de Agendamento para a Terceirizada (Priority: P1) 🎯 MVP

Quando um instrumentador ou administrador cancela um agendamento que já havia sido enviado ou confirmado na terceirizada, o cancelamento precisa ser propagado de forma assíncrona e idempotente para encerrar a calibração externa e interromper definitivamente o polling daquele agendamento.

**Why this priority**: Sem a propagação de cancelamento, a camada de integração continua consultando periodicamente na terceirizada uma calibração cancelada internamente, gerando ruído operacional e risco de coletar certificado para um agendamento cancelado.

**Independent Test**: Cancelar um agendamento em estado `AGENDADO_TERCEIRIZADA` (ou `SOLICITACAO_ENVIADA`), verificando: (1) emissão transacional (via Outbox) de comando de cancelamento externo, (2) consumo idempotente na camada de integração acionando o cancelamento na terceirizada, (3) transição do registro de integração para `CANCELADA` impedindo novas consultas de polling, e (4) publicação do evento de confirmação `BookingCancelled`.

**Acceptance Scenarios**:

1. **Given** um agendamento em estado `AGENDADO_TERCEIRIZADA` com identificador externo confirmado, **When** um usuário autorizado cancela o agendamento com motivo válido, **Then** o status muda para `CANCELADO`, um comando de cancelamento externo é gravado no Outbox na mesma transação e a camada de integração cancela a calibração na terceirizada, marcando a integração como `CANCELADA` e cessando o polling.
2. **Given** um agendamento ainda em `PENDENTE_APROVACAO` ou `FALHA_INTEGRACAO` (sem calibração ativa na terceirizada), **When** é cancelado, **Then** o status muda para `CANCELADO` sem disparar comando desnecessário à terceirizada.
3. **Given** uma calibração externa já removida (`404` na terceirizada) ou entrega duplicada do comando de cancelamento, **When** a camada de integração processa o comando, **Then** trata de forma idempotente, garante status `CANCELADA` e não gera loop de falhas.

---

### User Story 3 - Rigor Metrológico na Validação de Certificados (`APROVADO` vs `REPROVADO`) (Priority: P1) 🎯 MVP

A data da próxima calibração de um instrumento industrial só pode avançar para o próximo ciclo metrológico após a **aprovação técnica** do certificado por um instrumentador. Caso o certificado seja **reprovado**, o instrumento deve permanecer em estado de atenção/pendência e permitir abertura imediata de novo agendamento corretivo.

**Why this priority**: Avançar `dataProximaCalibracao` na coleta automática antes da validação humana mascarava instrumentos reprovados como `NO_PRAZO` no painel de vencimentos, criando risco real em auditorias de qualidade industrial (PCC/PPRO).

**Independent Test**: Coletar um certificado e verificar que `dataProximaCalibracao` permanece inalterada enquanto estiver em `AGUARDANDO_VALIDACAO`; validar um cenário como `APROVADO` verificando avanço de `dataUltimaCalibracao`/`dataProximaCalibracao`/`ultimoNumeroCertificado`, e validar outro cenário como `REPROVADO` verificando preservação da data de vencimento original (e abertura opcional de novo agendamento `PENDENTE_APROVACAO` quando solicitado).

**Acceptance Scenarios**:

1. **Given** um evento `CertificateCollected` recebido para um instrumento com vencimento `D0`, **When** o certificado é registrado em `AGUARDANDO_VALIDACAO`, **Then** o sistema **não** altera `dataProximaCalibracao` nem `dataUltimaCalibracao` do instrumento até o parecer técnico.
2. **Given** um certificado em `AGUARDANDO_VALIDACAO`, **When** o instrumentador valida como `APROVADO`, **Then** o sistema atualiza `dataUltimaCalibracao = dataCalibracao`, `dataProximaCalibracao = dataCalibracao + periodicidadeDias` e `ultimoNumeroCertificado = numeroCertificado`, conclui o agendamento e publica `CalibrationConcluded`.
3. **Given** um certificado em `AGUARDANDO_VALIDACAO`, **When** o instrumentador valida como `REPROVADO`, **Then** o sistema mantém `dataProximaCalibracao` sem avançar (mantendo alerta no painel), marca o certificado como `REPROVADO`, publica `CalibrationConcluded` e, quando sinalizado `reagendarCorretiva = true`, cria automaticamente um novo agendamento corretivo em `PENDENTE_APROVACAO`.

---

### User Story 4 - Sincronização Dinâmica do Parâmetro `DIAS_ANTECEDENCIA_AVISO` (Priority: P1)

Administradores precisam alterar o parâmetro `DIAS_ANTECEDENCIA_AVISO` (global ou específico por filial) no módulo de cadastros/parâmetros e ver essa janela de antecedência refletida automaticamente tanto na classificação `CALIBRAR` do painel de vencimentos quanto na seleção de instrumentos pelo monitor diário, sem reiniciar serviços.

**Why this priority**: Mantém consistência entre o cadastro de parâmetros operacionais e o comportamento efetivo do agendador/painel, respeitando a precedência filial → global.

**Independent Test**: Alterar `DIAS_ANTECEDENCIA_AVISO` para `60` dias em uma filial específica via API de parâmetros, aguardar a sincronização do evento CQRS de parâmetro e consultar o painel de vencimentos + executar o monitoramento verificando que um instrumento vencendo em 45 dias passa a ser classificado como `CALIBRAR` e elegível para agendamento apenas naquela filial.

**Acceptance Scenarios**:

1. **Given** uma alteração de parâmetro (`DIAS_ANTECEDENCIA_AVISO`) efetuada via API de parâmetros (global ou por filial), **When** a transação é confirmada, **Then** um evento `ParameterUpdated` é publicado de forma assíncrona e replicado como snapshot read-only no módulo de agendamento.
2. **Given** a Filial A com `DIAS_ANTECEDENCIA_AVISO = 60` e a Filial B sem override (usando global `30`), **When** o painel de vencimentos e o monitor avaliam instrumentos vencendo em `45` dias, **Then** o instrumento da Filial A é classificado como `CALIBRAR` e agendado, enquanto o da Filial B permanece `NO_PRAZO`.

---

### User Story 5 - API Gateway Unificado (Ponto Único de Entrada HTTP) (Priority: P1)

Consumidores web (frontend) e integradores externos precisam acessar todos os microserviços por meio de um único endereço base (API Gateway na porta `8080`), com roteamento unificado, validação JWT na borda, CORS centralizado, proteção contra abuso (*rate limiting*), propagação de rastreamento distribuído (`X-Correlation-Id` e W3C `traceparent`) e respostas de erro padronizadas em RFC 7807 quando um serviço de destino estiver indisponível.

**Why this priority**: Elimina a necessidade de o frontend conhecer 5 portas distintas, centraliza políticas de borda (CORS, rate limit, fallback `503`, pré-validação JWT) e simplifica o deploy em produção e na demonstração do TCC.

**Independent Test**: Enviar requisições pela porta do API Gateway (`8080`) para rotas de cada microserviço, verificando: (1) encaminhamento correto para o serviço de destino, (2) passagem livre de rotas públicas (`/api/v1/auth/login`, `/api/v1/health`), (3) rejeição `401` em RFC 7807 na borda para token ausente/inválido em rotas protegidas, (4) rejeição `429` em RFC 7807 ao exceder o limite de taxa, (5) resposta `503` em RFC 7807 quando um downstream está fora do ar, e (6) cabeçalho `X-Correlation-Id` propagado.

**Acceptance Scenarios**:

1. **Given** todos os microserviços registrados nas rotas do API Gateway, **When** um cliente chama `/api/v1/auth/login`, `/api/v1/instrumentos`, `/api/v1/painel/vencimentos`, `/api/v1/integracoes/status`, `/api/v1/integracoes/{id}/certificado/pdf` ou `/api/v1/notificacoes` na porta `8080`, **Then** o gateway encaminha a requisição ao microserviço correspondente preservando headers de autenticação, correlação e trace distribuído.
2. **Given** uma requisição sem token ou com JWT inválido/expirado direcionada a uma rota protegida, **When** chega ao API Gateway, **Then** é bloqueada imediatamente na borda com `401 Unauthorized` em `application/problem+json`.
3. **Given** excesso de requisições acima do limite configurado ou indisponibilidade do microserviço downstream, **When** o API Gateway processa a chamada, **Then** retorna `429 Too Many Requests` ou `503 Service Unavailable` em `application/problem+json` sem expor detalhes internos.

---

### User Story 6 - Serviço de Notificações por E-mail e Mensageria Externa (Priority: P1)

Instrumentadores e administradores precisam ser notificados automaticamente por **e-mail (SMTP)** e/ou **mensageria externa (Webhook HTTP compatível com Slack, Microsoft Teams ou bridges de WhatsApp)** sobre eventos críticos do ciclo de calibração: instrumentos próximos do vencimento detectados pelo monitor, falha de integração com a terceirizada, certificado coletado aguardando validação técnica e conclusão/reprovação de certificado.

**Why this priority**: Fecha o ciclo operacional real da indústria — em vez de exigir que o instrumentador entre manualmente no painel todos os dias, o sistema alerta proativamente os responsáveis com trilha de auditoria e reenvio, sem acoplar nem bloquear o fluxo de agendamento ou integração.

**Independent Test**: Publicar eventos Kafka (`CalibrationDueDetected`, `BookingFailed`, `CertificateCollected`, `CalibrationConcluded`) com destinatários sincronizados via `iam.technician.events` e canal Webhook configurado para a filial, verificando: (1) envio real de e-mail via SMTP de teste, (2) disparo real de POST JSON para servidor Webhook embarcado, (3) persistência do histórico auditável em `notificacoes` com idempotência, e (4) consulta paginada (`{data, meta}`) e reenvio manual via REST.

**Acceptance Scenarios**:

1. **Given** instrumentadores ativos sincronizados na filial e um canal Webhook ativo configurado para a filial, **When** ocorre `CertificateCollected` ou `BookingFailed`, **Then** o serviço de notificações envia alertas por e-mail (SMTP) aos destinatários aplicáveis e dispara payload JSON assinado/formatado para o Webhook configurado, persistindo o histórico com status `ENVIADA`.
2. **Given** indisponibilidade temporária do servidor SMTP ou do endpoint Webhook externo, **When** o envio falha, **Then** o registro de notificação é persistido com status `FALHA` e detalhe sanitizado do erro (sem vazamento de senhas/tokens), o erro é contabilizado em métrica/log `ERROR`, e um administrador pode acionar reenvio manual sem impactar os demais microserviços.
3. **Given** entrega duplicada de um mesmo evento Kafka (`eventId` repetido), **When** o serviço de notificações recebe novamente a mensagem, **Then** ignora o reprocessamento via controle de idempotência e não envia e-mails/webhooks duplicados.
4. **Given** um administrador da Filial A, **When** configura um canal Webhook ou consulta o histórico em `/api/v1/notificacoes`, **Then** visualiza e gerencia apenas os registros da própria filial (isolamento multi-filial).

---

### User Story 7 - Importação em Lote da Planilha `AN-NR-MAN-1001` e Stack Completa Docker Compose (Priority: P2)

Administradores precisam importar em lote os instrumentos existentes na planilha industrial `AN-NR-MAN-1001` (formatos `.xlsx` e `.csv`), criando automaticamente departamentos e terceirizadas ausentes e populando tanto o cadastro quanto o cronograma inicial de vencimentos, além de poder subir toda a plataforma integrada (bancos, Kafka, Mailpit, mock Metrika, os 5 microserviços e o API Gateway) com um único comando Docker Compose.

**Why this priority**: Elimina o cadastro manual de 1.223 instrumentos na implantação real e permite demonstrar a plataforma completa de ponta a ponta em minutos durante a apresentação do TCC.

**Independent Test**: Enviar um arquivo `.xlsx` (e um `.csv`) no formato da `AN-NR-MAN-1001` para `POST /api/v1/instrumentos/importacao`, verificando criação automática de departamentos/terceirizadas, upsert idempotente por TAG na filial, relatório de criados/atualizados/erros por linha, sincronização do cronograma inicial para o painel de vencimentos, e validar `docker compose -f docker-compose.stack.yml config -q`.

**Acceptance Scenarios**:

1. **Given** um arquivo `.xlsx` (abas `SEMESTRAL`/`ANUAL`) ou `.csv` no layout da `AN-NR-MAN-1001`, **When** um `ADMINISTRADOR` envia o arquivo para `POST /api/v1/instrumentos/importacao`, **Then** o sistema cria/atualiza instrumentos na filial de destino, cria departamentos e terceirizadas ausentes, propaga eventos CQRS incluindo datas iniciais de calibração/certificado anterior quando presentes e retorna resumo `{totalLidas, criados, atualizados, ignorados, erros}`.
2. **Given** linhas com erros pontuais (ex.: TAG vazia ou data inválida) misturadas a linhas válidas, **When** a importação é executada, **Then** as linhas válidas são importadas e as inválidas são reportadas detalhadamente em `erros[]` com número da linha e motivo sem abortar o lote inteiro.
3. **Given** o arquivo `docker-compose.stack.yml` na raiz do backend, **When** validado e executado, **Then** orquestra PostgreSQL (5 bancos isolados), Kafka KRaft, Mailpit (SMTP + UI web), `system-api-mock` (Metrika), os 5 microserviços (`iam`, `equipment`, `scheduling`, `integration`, `notification`) e o `api-gateway` na porta `8080` conectados à mesma rede `fabrica-net`.

---

### Edge Cases

- **Segredos de Webhook e SMTP:** URLs de webhook com tokens/query params ou senhas SMTP nunca podem aparecer em texto puro nos logs, nas respostas REST de listagem de canais (`segredoMascarado`) ou nos erros RFC 7807.
- **Reenvio de importação da mesma planilha (idempotência):** Reimportar o mesmo arquivo `.xlsx`/`.csv` na mesma filial deve atualizar os registros existentes pela chave `(filialId, tag)` sem duplicar instrumentos, departamentos nem terceirizadas.
- **Cancelamento concorrente com coleta de certificado:** Se um agendamento já estiver em `CONCLUIDO` ou `CANCELADO`, tentativas adicionais de cancelamento retornam `422` (RFC 7807), e se `CertificateCollected` chegar após o agendamento já ter sido `CANCELADO`, o `SagaOrchestratorService` ignora o evento com registro de idempotência para não reabrir um agendamento cancelado.
- **PDF indisponível na terceirizada (`404`/`5xx`):** O proxy PDF aplica retry em falhas transitórias `5xx`/timeout e reautenticação em `401`, devolvendo `502 Bad Gateway` (ou `404` se a calibração não existir) em RFC 7807 sanitizado.
- **Parâmetro `DIAS_ANTECEDENCIA_AVISO` inválido:** O `equipment-service` deve rejeitar valores não numéricos ou `<= 0` para `DIAS_ANTECEDENCIA_AVISO` com `422` RFC 7807, e o `scheduling-service` aplica fallback defensivo (`30`) caso o snapshot contenha valor ausente.
- **Módulo `api-gateway` e `notification-service` frente à Constitution v1.0.0:** Como a Constitution v1.0.0 fixava exatamente 4 microserviços, a introdução do `api-gateway` e do `notification-service` (`notification_db`) requer **emenda formal `MINOR` (`Constitution v1.1.0`)** acompanhada de `ADR-007` aprovada antes da implementação.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: `integration-service` MUST expor `GET /api/v1/integracoes/{agendamentoId}/certificado/pdf` validando JWT e isolamento de `filialId`, baixando os bytes do PDF de forma autenticada no Metrika (`GET /api/v1/calibracoes/{id}/certificado`) com reauth `401` e retry `5xx`/timeout, registrando `LogIntegracao(PDF_DOWNLOADED)` e retornando `application/pdf` com `Content-Disposition: attachment`.
- **FR-002**: `CertificadoResponse` no `scheduling-service` MUST incluir o campo `downloadPdfPath` (`/api/v1/integracoes/{agendamentoId}/certificado/pdf`) para consumo direto pelo frontend via API Gateway.
- **FR-003**: `AgendamentoService.cancelar` no `scheduling-service` MUST gravar `OutboxEvent` e publicar `CancelExternalCalibrationCommand` em `scheduling.calibration.commands` sempre que o agendamento cancelado estiver em `SOLICITACAO_ENVIADA` ou `AGENDADO_TERCEIRIZADA`.
- **FR-004**: `integration-service` MUST consumir `CancelExternalCalibrationCommand` de forma idempotente, chamar `DELETE /api/v1/calibracoes/{externalCalibrationId}` no Metrika (tratando `204` e `404` como sucesso idempotente), atualizar `IntegracaoCalibracao.status = CANCELADA` (excluindo o item de futuros pollings), gravar `LogIntegracao(BOOKING_CANCELLED)` e publicar `BookingCancelled` em `integration.calibration.events`.
- **FR-005**: `SagaOrchestratorService.handleCertificateCollected` MUST **não** alterar `dataUltimaCalibracao`, `dataProximaCalibracao` ou `ultimoNumeroCertificado` no snapshot do instrumento ao coletar o certificado; também MUST ignorar `CertificateCollected` se o agendamento já estiver `CANCELADO`.
- **FR-006**: `CertificadoService.validar` MUST atualizar `dataUltimaCalibracao`, `dataProximaCalibracao = dataCalibracao + periodicidadeDias` e `ultimoNumeroCertificado` **exclusivamente** quando `statusValidacao == APROVADO`. Quando `statusValidacao == REPROVADO`, MUST preservar `dataProximaCalibracao` inalterada e, caso `request.reagendarCorretiva == true`, criar um novo agendamento corretivo em `PENDENTE_APROVACAO` na mesma transação.
- **FR-007**: `equipment-service` MUST validar valores positivos (`> 0`) para `DIAS_ANTECEDENCIA_AVISO` e publicar evento pós-commit `ParameterUpdated` no tópico `equipment.parameter.events` sempre que um parâmetro for alterado.
- **FR-008**: `scheduling-service` MUST consumir `equipment.parameter.events` (idempotente com guarda `updatedAt`), persistir em `parametro_snapshots` (com migração Flyway `V2`) e resolver dinamicamente `DIAS_ANTECEDENCIA_AVISO` por filial (precedência: filial → global → fallback configurado `30`) tanto em `PainelVencimentoService` quanto em `VencimentoMonitorService` sem introduzir `N+1`.
- **FR-009**: `equipment-service` MUST expor `POST /api/v1/instrumentos/importacao` restrito a `ADMINISTRADOR` (`multipart/form-data`, suportando `.xlsx` no layout da `AN-NR-MAN-1001` e `.csv` UTF-8), com criação automática de departamentos/terceirizadas ausentes, upsert por `(filialId, tag)`, relatório `{totalLidas, criados, atualizados, ignorados, erros[]}` e propagação CQRS dos dados iniciais de cronograma (`dataUltimaCalibracao`, `dataProximaCalibracao`, `ultimoNumeroCertificado`) para o `scheduling-service`.
- **FR-010**: O repositório `fabrica-backend` MUST incluir o novo módulo Maven `api-gateway` (porta `8080`, Spring Cloud Gateway) roteando `/api/v1/auth/**` e `/api/v1/instrumentadores/**` → `iam-service`, `/api/v1/{filiais,departamentos,terceirizadas,instrumentos,parametros}/**` → `equipment-service`, `/api/v1/{painel,monitoramento,agendamentos,certificados}/**` → `scheduling-service`, `/api/v1/integracoes/**` → `integration-service` e `/api/v1/{notificacoes,canais-notificacao}/**` → `notification-service`.
- **FR-011**: `api-gateway` MUST implementar: (1) CORS centralizado parametrizável, (2) pré-validação JWT stateless via `fabrica-platform-common` retornando `401` RFC 7807 nas rotas protegidas (liberando `/api/v1/auth/**` e `/api/v1/health`), (3) injeção/propagação de `X-Correlation-Id` e trace W3C OTel, (4) rate limiting retornando `429` RFC 7807, (5) fallback de indisponibilidade retornando `503` RFC 7807, e (6) `application-prod.yml` *fail-fast* + `Dockerfile` multi-stage non-root.
- **FR-012**: O repositório `fabrica-backend` MUST incluir o novo microserviço `notification-service` (porta `8085`, banco isolado `notification_db` com Flyway `V1__init.sql`, `application-prod.yml` *fail-fast*, observabilidade OTel e `Dockerfile` multi-stage non-root).
- **FR-013**: `scheduling-service` MUST publicar `CalibrationDueDetected` em `scheduling.calibration.events` (via Outbox) quando `VencimentoMonitorService` criar agendamentos automáticos ou pendentes de aprovação, permitindo notificação proativa.
- **FR-014**: `notification-service` MUST consumir `iam.technician.events` (mantendo `destinatario_snapshots`), `scheduling.calibration.events` (`CalibrationDueDetected`, `CalibrationConcluded`, `BookingCancelled`) e `integration.calibration.events` (`BookingFailed`, `CertificateCollected`) com idempotência (`eventos_processados`) e `DefaultErrorHandler` + `.DLT`.
- **FR-015**: `notification-service` MUST suportar despacho assíncrono em dois canais: **E-mail (SMTP)** via `JavaMailSender` (usando Mailpit em dev e SMTP autenticado em prod) e **Mensageria Externa (Webhook HTTP POST JSON)** configurável por filial (compatível com Slack/Teams/WhatsApp Bridge), registrando cada envio em `notificacoes`, mascarando segredos em logs/respostas e contabilizando a métrica `fabrica.notifications.sent` (`channel`, `eventType`, `outcome`).
- **FR-016**: `notification-service` MUST expor endpoints REST sob `/api/v1/notificacoes` (listagem paginada `{data, meta}` multi-filial + `POST /api/v1/notificacoes/{id}/reenviar` para `ADMINISTRADOR`) e `/api/v1/canais-notificacao` (CRUD multi-filial para `ADMINISTRADOR`), além de `GET /api/v1/health`, todos em conformidade com RFC 7807.
- **FR-017**: O repositório `fabrica-backend` MUST atualizar `infra/postgres/init-databases.sql` (adicionando `notification_db`), criar `docker-compose.stack.yml` (subindo PostgreSQL, Kafka, Mailpit, `system-api-mock`, os 5 microserviços e `api-gateway` na rede `fabrica-net`) e atualizar `.github/workflows/ci.yml` para validar todos os 7 módulos Maven e o novo `docker-compose.stack.yml`.
- **FR-018**: A expansão da arquitetura (`api-gateway` + `notification-service`) e todas as decisões da Spec `007` MUST ser formalizadas em `ADR-007`, emenda `Constitution v1.1.0` (mediante aprovação humana) e atualização dos documentos auxiliares em `tcc1/Documentos auxiliares/`.

### Key Entities / Artifacts

- **ParametroSnapshot (`scheduling_db.parametro_snapshots`)**: Réplica CQRS read-only de parâmetros operacionais (`id`, `chave`, `filial_id` [`"GLOBAL"` ou UUID], `valor`, `updated_at`).
- **Notificacao (`notification_db.notificacoes`)**: Histórico auditável de envios (`id`, `filial_id`, `evento_origem_id`, `tipo_evento`, `canal` [`EMAIL`/`WEBHOOK`], `destinatario`, `assunto`, `corpo_resumo`, `status` [`PENDENTE`/`ENVIADA`/`FALHA`], `tentativas`, `ultimo_erro`, `enviado_em`, `created_at`).
- **CanalNotificacao (`notification_db.canais_notificacao`)**: Configuração de canais externos por filial (`id`, `filial_id`, `tipo` [`EMAIL_EXTRA`/`WEBHOOK`], `nome`, `destino` [e-mail ou URL], `segredo_header`, `eventos_habilitados`, `ativo`, `created_at`, `updated_at`).
- **DestinatarioSnapshot (`notification_db.destinatario_snapshots`)**: Réplica CQRS de instrumentadores/administradores (`id`, `nome`, `email`, `role`, `filial_id`, `ativo`, `updated_at`).
- **API Gateway (`api-gateway`)**: Módulo Maven Spring Cloud Gateway na porta `8080` com roteamento unificado, JWT edge filter, CORS, rate limiting, fallback `503` RFC 7807 e OTel.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Download do PDF do certificado retorna `200 OK` (`application/pdf`) via proxy autenticado respeitando isolamento de `filialId` (`403` para outra filial) sem expor credenciais do Metrika.
- **SC-002**: Cancelamento de agendamento em `AGENDADO_TERCEIRIZADA` propaga `CancelExternalCalibrationCommand`, aciona `DELETE /api/v1/calibracoes/{id}` no Metrika, transita `IntegracaoCalibracao` para `CANCELADA` e impede novas consultas no polling.
- **SC-003**: Certificados em `AGUARDANDO_VALIDACAO` ou validados como `REPROVADO` não avançam `dataProximaCalibracao`; apenas validação `APROVADO` avança o ciclo, e `reagendarCorretiva = true` cria novo agendamento `PENDENTE_APROVACAO`.
- **SC-004**: Alteração de `DIAS_ANTECEDENCIA_AVISO` no `equipment-service` atualiza `parametro_snapshots` no `scheduling-service` e altera dinamicamente o filtro `CALIBRAR` e o `VencimentoMonitorService` com precedência filial → global.
- **SC-005**: Importação de planilha `.xlsx` (layout `AN-NR-MAN-1001`) e `.csv` cria/atualiza instrumentos, departamentos e terceirizadas de forma idempotente, reporta erros linha a linha e sincroniza datas de cronograma inicial para o painel.
- **SC-006**: `api-gateway` roteia requisições para os 5 microserviços na porta `8080`, bloqueia requisições sem JWT válido com `401` RFC 7807, aplica rate limit (`429` RFC 7807), devolve `503` RFC 7807 em fallback e propaga `X-Correlation-Id`.
- **SC-007**: `notification-service` entrega alertas reais via SMTP e Webhook HTTP para eventos da Saga (`CalibrationDueDetected`, `BookingFailed`, `CertificateCollected`, `CalibrationConcluded`) com idempotência, DLT, isolamento multi-filial e reenvio.
- **SC-008**: 100% da suíte Maven (`mvn test -B` nos 7 módulos: `fabrica-platform-common`, `iam-service`, `equipment-service`, `scheduling-service`, `integration-service`, `notification-service`, `api-gateway`) passa sem falhas/skips e todos os 4 Docker Composes (`docker-compose.yml`, `docker-compose.stack.yml`, `docker-compose.observability.dev.yml`, `docker-compose.observability.prod.yml`) passam em `docker compose config -q`.
