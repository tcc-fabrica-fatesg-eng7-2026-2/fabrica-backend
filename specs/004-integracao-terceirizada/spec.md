# Feature Specification: Camada Anticorrupção de Integração com a Empresa Terceirizada e Coleta Automática de Certificados

**Feature Branch**: `004-integracao-terceirizada`

**Created**: 2026-11-30

**Status**: Draft

**Input**: User description: "Desenvolver o gateway de integração (Camada Anticorrupção) com o sistema da empresa terceirizada (mock Metrika), consumindo comandos da Saga de agendamento para abrir calibrações externas, executando rotina em segundo plano (polling) para coletar números e referências de certificados emitidos, registrando trilha de auditoria e falhas com resiliência e preparando o ponto de recepção de conclusões para futura exportação ERP."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Abertura Automatizada de Calibrações na Empresa Terceirizada (Priority: P1)

Quando um agendamento de calibração é disparado pelo módulo de agendamentos (`BookExternalCalibrationCommand`), o serviço de integração precisa autenticar-se junto ao sistema da empresa terceirizada, localizar ou registrar o equipamento correspondente pela TAG, abrir a ordem de calibração externa de forma idempotente e informar o resultado (`BookingSucceeded` ou `BookingFailed`) ao orquestrador da Saga.

**Why this priority**: Elimina o trabalho manual do instrumentador de acessar o portal da terceirizada para solicitar cada calibração e fecha a primeira metade da Saga distribuída.

**Independent Test**: Pode ser testada enviando um comando `BookExternalCalibrationCommand` contra um simulador do sistema da terceirizada (testando tanto equipamento já existente pela TAG quanto equipamento novo, além de cenário de falha externa), verificando o registro local de rastreamento, a idempotência em reenvio e a emissão exata de `BookingSucceeded` ou `BookingFailed`.

**Acceptance Scenarios**:

1. **Given** um comando `BookExternalCalibrationCommand` recebido para um agendamento cuja TAG ainda não está mapeada localmente, **When** o serviço processa o comando, **Then** ele se autentica no sistema externo, pesquisa o equipamento pela TAG (cadastrando-o automaticamente se não existir), cria a calibração externa, registra o vínculo entre o agendamento interno e o identificador externo da calibração e publica `BookingSucceeded`.
2. **Given** um comando `BookExternalCalibrationCommand` recebido novamente para um agendamento que já possui calibração aberta com sucesso no sistema externo, **When** o comando duplicado é processado, **Then** o serviço NÃO abre uma segunda calibração na terceirizada (idempotência) e preserva o vínculo já registrado.
3. **Given** indisponibilidade, erro de autenticação irreparável ou rejeição definitiva pelo sistema externo durante a tentativa de abertura, **When** as tentativas automáticas se esgotam, **Then** o serviço registra o erro detalhado no rastreamento e na trilha de auditoria, marca a integração como falha e publica `BookingFailed` com o motivo para que o orquestrador execute a compensação da Saga.

---

### User Story 2 - Rotina em Segundo Plano (Polling) para Coleta Automática de Certificados (Priority: P1)

Como o sistema da empresa terceirizada não envia notificações ativas (webhooks), uma rotina periódica em segundo plano — e também acionável sob demanda por um usuário autorizado — precisa consultar todas as calibrações externas em aberto, identificar aquelas finalizadas com certificado emitido e publicar automaticamente os dados coletados (`CertificateCollected`) para o módulo de agendamentos.

**Why this priority**: Substitui a conferência e digitação manual dos números de certificado na planilha `AN-NR-MAN-1001`, cumprindo o objetivo central do projeto integrado TCC + Fábrica de Software.

**Independent Test**: Pode ser testada com calibrações abertas (uma ainda em andamento e outra já finalizada com número de certificado no simulador externo), executando a rotina de sincronização e verificando que apenas a finalizada gera `CertificateCollected`, muda o status local para `CERTIFICADO_COLETADO` e não volta a ser consultada nem reemitida em execuções seguintes.

**Acceptance Scenarios**:

1. **Given** uma calibração rastreada em status `AGENDADA` cujo registro no sistema externo ainda não está finalizado (sem certificado emitido), **When** a rotina de coleta é executada, **Then** o serviço registra o instante da última consulta, mantém o status como `AGENDADA` e não emite evento de certificado.
2. **Given** uma calibração rastreada em status `AGENDADA` cujo registro no sistema externo atingiu situação finalizada com número de certificado preenchido, **When** a rotina de coleta é executada, **Then** o serviço extrai número do certificado, data da calibração, data de emissão, conformidade e link de referência do documento PDF, atualiza o rastreamento para `CERTIFICADO_COLETADO` e publica `CertificateCollected`.
3. **Given** uma calibração já marcada localmente como `CERTIFICADO_COLETADO`, **When** a rotina de coleta roda novamente, **Then** ela é ignorada, garantindo que nenhum evento duplicado de certificado seja publicado.
4. **Given** falha temporária ao consultar uma calibração específica durante um ciclo de coleta com múltiplas calibrações abertas, **When** a rotina percorre o lote, **Then** a falha daquele item é registrada em log/auditoria sem interromper o processamento das demais calibrações do lote.

---

### User Story 3 - Painel de Rastreabilidade, Logs de Integração e Disparo Sob Demanda (Priority: P2)

Administradores e instrumentadores autorizados precisam acompanhar o estado das integrações externas de sua filial (identificadores internos e externos, status, contagem de tentativas, último erro e última consulta), consultar os logs de auditoria das chamadas externas, acionar uma sincronização manual imediata e verificar publicamente a disponibilidade operacional do serviço.

**Why this priority**: Fornece transparência operacional para diagnóstico de falhas com a terceirizada e viabiliza demonstrações determinísticas durante testes e apresentação à banca do TCC.

**Independent Test**: Pode ser testada consultando o indicador público de disponibilidade, listando integrações e logs filtrados por filial/agendamento/status, validando isolamento multi-filial e disparando a sincronização sob demanda.

**Acceptance Scenarios**:

1. **Given** qualquer cliente não autenticado, **When** consulta a disponibilidade do serviço de integração, **Then** recebe resposta imediata confirmando estado operacional ativo.
2. **Given** um usuário autenticado com acesso à sua filial, **When** consulta o status das integrações ou os logs de auditoria, **Then** visualiza apenas os registros da sua filial (ou de todas, se administrador global) com status, identificadores externos, tentativas e mensagens de erro.
3. **Given** um usuário autenticado, **When** aciona a sincronização sob demanda de certificados, **Then** a rotina de coleta é executada imediatamente e retorna um resumo quantitativo (consultadas, certificados coletados, ainda pendentes e erros).

---

### User Story 4 - Recepção de Conclusão de Calibração para Futura Exportação ERP (Priority: P3)

Quando uma calibração tem seu certificado validado tecnicamente e o módulo de agendamentos publica `CalibrationConcluded`, o serviço de integração deve consumir o evento de forma idempotente e registrar um prontuário de exportação na trilha de auditoria (preparado para futura integração real com o ERP corporativo fora do escopo operacional da v1).

**Why this priority**: Mantém o ponto de extensão arquitetural íntegro e auditável conforme o escopo v1 definido na governança do projeto, sem criar acoplamento a um ERP indisponível no ambiente acadêmico.

**Independent Test**: Pode ser testada publicando `CalibrationConcluded` (inclusive em duplicidade) e verificando que o prontuário de exportação é gravado uma única vez com status `PENDENTE_ERP_V2` / `REGISTRADO_AUDITORIA` e consultável nos logs de integração.

**Acceptance Scenarios**:

1. **Given** um evento `CalibrationConcluded` recebido após validação técnica de um certificado, **When** o serviço processa o evento, **Then** registra um log estruturado de fechamento/exportação ERP de forma idempotente (ignorando reentregas com mesmo identificador de evento).

---

### Edge Cases

- O que acontece quando a credencial de sessão junto ao sistema externo expira durante uma requisição de criação ou coleta? O serviço MUST renovar automaticamente a autenticação no sistema externo e repetir a chamada de forma transparente antes de considerar falha.
- O que acontece quando um comando de reenvio (`BookExternalCalibrationCommand` após `FALHA_INTEGRACAO`) chega para um agendamento que falhou anteriormente? O serviço MUST permitir nova tentativa reaproveitando/atualizando o registro de integração existente e incrementando o contador de tentativas.
- O que acontece quando o sistema externo retorna erro temporário (timeout ou indisponibilidade momentânea)? O serviço MUST aplicar retentativas limitadas com intervalo controlado antes de falhar definitivamente e publicar `BookingFailed`.
- O que acontece se uma calibração externa retornar finalizada (`situacao` concluída), mas sem número de certificado preenchido? O serviço MUST tratar o registro como ainda incompleto (mantendo em `AGENDADA` e registrando aviso no log) até que o número do certificado esteja presente.
- O que acontece quando um usuário de uma filial tenta consultar integrações ou logs pertencentes a outra filial? O sistema MUST negar o acesso mantendo o isolamento multi-filial.
- O que acontece se credenciais de acesso ao sistema externo aparecerem em exceções ou logs? O sistema MUST nunca persistir nem expor senhas ou tokens externos na trilha de auditoria ou em respostas de erro.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O sistema MUST consumir comandos `BookExternalCalibrationCommand` emitidos pelo módulo de agendamentos e manter controle transacional de idempotência por identificador de evento e por `agendamentoId`.
- **FR-002**: O sistema MUST autenticar-se junto ao sistema da empresa terceirizada, armazenar em memória a credencial temporária de acesso e reautenticar-se automaticamente em caso de expiração ou recusa de credencial.
- **FR-003**: Antes de abrir uma calibração externa, o sistema MUST resolver o equipamento correspondente no sistema externo: reutilizar mapeamento local existente (`tag ↔ externalEquipmentId`), pesquisar pela TAG no sistema externo ou cadastrar o equipamento automaticamente quando não existir.
- **FR-004**: O sistema MUST abrir a calibração no sistema externo vinculada ao equipamento resolvido, persistir o rastreamento (`agendamentoId`, `filialId`, `instrumentoId`, `tag`, `externalEquipmentId`, `externalCalibrationId`, `status = AGENDADA`) e emitir `BookingSucceeded`.
- **FR-005**: Em caso de falha definitiva (após retentativas configuráveis) ao abrir uma calibração externa, o sistema MUST atualizar o rastreamento para `FALHA_ENVIO` com o motivo do erro, registrar na trilha de auditoria e emitir `BookingFailed` para compensação da Saga.
- **FR-006**: O sistema MUST suportar reenvio para um agendamento previamente em `FALHA_ENVIO`, incrementando o contador de tentativas sem duplicar registros de rastreamento.
- **FR-007**: O sistema MUST executar rotina periódica em segundo plano (polling) — e permitir disparo manual sob demanda — para consultar todas as calibrações rastreadas em status `AGENDADA` junto ao sistema externo.
- **FR-008**: Quando uma calibração consultada no sistema externo estiver finalizada e possuir número de certificado não vazio, o sistema MUST coletar número do certificado, data da calibração, data de emissão, conformidade e URL de referência do PDF, atualizar o rastreamento para `CERTIFICADO_COLETADO` e emitir `CertificateCollected`.
- **FR-009**: O sistema MUST garantir isolamento de falhas por item durante o ciclo de polling: erro em uma calibração não pode abortar a verificação das demais calibrações abertas.
- **FR-010**: O sistema MUST registrar em uma trilha de auditoria (`LogIntegracao`) cada operação relevante (abertura, reenvio, erro externo, coleta de certificado e registro de conclusão ERP) com carimbo temporal, tipo de operação, sucesso/falha e detalhe sanitizado (sem senhas ou tokens).
- **FR-011**: O sistema MUST consumir `CalibrationConcluded` de forma idempotente e registrar o prontuário de conclusão na trilha de auditoria para futura exportação ERP.
- **FR-012**: O sistema MUST disponibilizar endpoints autenticados (com isolamento multi-filial) para consultar o status das integrações, consultar logs de auditoria filtrados e disparar manualmente a rotina de sincronização de certificados.
- **FR-013**: O sistema MUST disponibilizar verificação pública de disponibilidade operacional e retornar erros estruturados e padronizados em todas as operações.

### Key Entities *(include if feature involves data)*

- **IntegracaoCalibracao**: Registro de rastreamento da calibração externa (`id`, `agendamentoId` único, `filialId`, `instrumentoId`, `instrumentoTag`, `externalEquipmentId`, `externalCalibrationId`, `status` — `PENDENTE`/`AGENDADA`/`CERTIFICADO_COLETADO`/`FALHA_ENVIO`, `tentativas`, `ultimoErro`, `numeroCertificadoColetado`, `ultimaConsultaEm`, `coletadoEm`, datas de auditoria).
- **MapeamentoEquipamentoExterno**: Cache persistente do vínculo entre um instrumento interno e o identificador do equipamento na terceirizada (`instrumentoId`, `filialId`, `tag`, `externalEquipmentId`, `updatedAt`).
- **LogIntegracao**: Trilha imutável de auditoria das interações externas e fechamentos (`id`, `filialId`, `agendamentoId`, `tipoOperacao`, `sucesso`, `codigoStatusExterno`, `mensagem`, `ocorridoEm`).
- **EventoProcessado**: Controle de idempotência (`eventId`, `eventType`, `processedAt`) para evitar reprocessamento de comandos ou eventos reentregues.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos comandos `BookExternalCalibrationCommand` válidos abrem a calibração no sistema da terceirizada (com resolução automática do equipamento) e retornam `BookingSucceeded` sem duplicação em reentrega.
- **SC-002**: 100% das falhas externas definitivas resultam em registro auditável e emissão de `BookingFailed`, permitindo compensação limpa e reenvio posterior sem perda de rastreabilidade.
- **SC-003**: 100% das calibrações finalizadas com certificado no sistema externo são coletadas automaticamente pela rotina de polling e convertidas em um único evento `CertificateCollected` sem duplicidade.
- **SC-004**: 100% dos cenários de aceitação das User Stories 1 a 4 (incluindo reautenticação automática, retry em falha transitória, isolamento de erros no lote de polling, idempotência e isolamento multi-filial) passam em testes automatizados.
- **SC-005**: A verificação pública de disponibilidade responde em menos de 1 segundo e nenhum segredo ou credencial externa aparece em logs ou respostas.

## Assumptions

- O sistema da empresa terceirizada na v1 é o mock **Metrika** (`system-api-mock`), executando por padrão em `http://localhost:8000/api/v1`, com autenticação por usuário/senha, criação/consulta de equipamentos e criação/consulta de calibrações (`situacao = 99` indicando calibração finalizada e conferida com campo `certificado` preenchido).
- O `cliente_id`, `tipo_equipamento_id` e `fabricante_id` padrão exigidos pelo Metrika ao cadastrar um equipamento novo serão configuráveis por propriedades do serviço de integração (utilizando valores padrão válidos existentes no seed do `system-api-mock`, como `cliente_id = 1213`, `classificacao = 30`), podendo ser sobrescritos pelo `terceirizadaCodigoExterno` quando informado.
- A exportação efetiva para o ERP SAP permanece fora do escopo operacional da v1 (conforme ADR-002), sendo registrado apenas o prontuário auditável de conclusão ao receber `CalibrationConcluded`.
- A autenticação dos endpoints administrativos/consulta deste serviço segue o mesmo modelo stateless das Specs `002` e `003`.
