# Feature Specification: Agendamento de Calibrações, Orquestração de Ciclo de Vida e Gestão de Certificados

**Feature Branch**: `003-agendamento-certificados`

**Created**: 2026-11-29

**Status**: Draft

**Input**: User description: "Desenvolver o motor de monitoramento de vencimentos, agendamento manual e automático de calibrações, orquestração assíncrona do ciclo de vida com a empresa terceirizada, registro e validação técnica de certificados metrológicos (cobrindo os campos de calibração e certificação da planilha AN-NR-MAN-1001) e publicação do evento de conclusão para rastreabilidade."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Sincronização de Referências e Painel de Vencimentos (Priority: P1)

Instrumentadores e administradores precisam visualizar um painel consolidado de vencimentos dos instrumentos ativos de sua filial (filtrável por departamento, status em dias — `NO_PRAZO`, `CALIBRAR`, `ATRASADO` — e busca por TAG/nome), mantido automaticamente atualizado a partir das alterações cadastrais de instrumentos, departamentos, empresas terceirizadas e instrumentadores, sem precisar manipular planilhas manuais.

**Why this priority**: Substituir a verificação manual na planilha `AN-NR-MAN-1001` é a dor central da indústria; o painel de vencimentos baseado em cópias sincronizadas fornece visibilidade imediata de quais instrumentos estão próximos do prazo ou vencidos.

**Independent Test**: Pode ser testada processando notificações de criação/atualização de instrumento, departamento, terceirizada e instrumentador, registrando a data-base de calibração/vencimento e consultando o painel de vencimentos filtrando por filial, departamento e situação em dias (`NO_PRAZO`, `CALIBRAR`, `ATRASADO`).

**Acceptance Scenarios**:

1. **Given** notificações de ciclo de vida recebidas dos módulos de cadastros (instrumentos, departamentos, terceirizadas e instrumentadores), **When** essas notificações são processadas pelo módulo de agendamento, **Then** as cópias locais de leitura são criadas ou atualizadas de forma idempotente, preservando dados históricos de calibração já existentes.
2. **Given** instrumentos ativos sincronizados na filial do usuário com datas de próxima calibração distintas (uma acima da janela de aviso, uma dentro dos próximos 30 dias e uma no passado), **When** o usuário consulta o painel de vencimentos, **Then** o sistema classifica corretamente cada instrumento em `NO_PRAZO`, `CALIBRAR` ou `ATRASADO` e informa os dias restantes (ou dias de atraso) e o último número de certificado.
3. **Given** um instrumento recém-cadastrado cuja última calibração ainda veio do legado da planilha, **When** um instrumentador ou administrador informa sua data de última calibração (ou próxima calibração prevista) e número de certificado anterior, **Then** o sistema atualiza o cronograma do instrumento recalculando automaticamente `dataProximaCalibracao = dataUltimaCalibracao + periodicidadeDias` quando a próxima data não for informada explicitamente.

---

### User Story 2 - Monitoramento de Prazos, Aprovação e Abertura de Agendamentos (Priority: P1)

O sistema precisa monitorar continuamente os prazos dos instrumentos ativos (via rotina periódica automática e também sob demanda) e abrir agendamentos de calibração sem duplicidade: instrumentos configurados como automáticos avançam diretamente para solicitação externa, enquanto instrumentos manuais aguardam aprovação explícita do instrumentador; também deve ser possível abrir um agendamento manual avulso a qualquer momento.

**Why this priority**: Automatizar a detecção de vencimentos e o fluxo de aprovação/disparo elimina esquecimentos que causam não conformidades em auditorias de qualidade industrial.

**Independent Test**: Pode ser testada executando a rotina de varredura sobre instrumentos vencendo (um automático, um manual e um que já possui agendamento aberto), verificando que o automático gera comando de solicitação externa imediato, o manual fica em `PENDENTE_APROVACAO` até aprovação explícita e o terceiro não gera duplicidade; também testando abertura manual avulsa e cancelamento.

**Acceptance Scenarios**:

1. **Given** um instrumento ativo com `agendamentoAutomatico = true`, empresa terceirizada padrão definida, sem agendamento aberto e com `dataProximaCalibracao` dentro da janela de antecedência (padrão 30 dias) ou atrasada, **When** a rotina de monitoramento de vencimentos é executada, **Then** o sistema cria um agendamento com status `SOLICITACAO_ENVIADA` e emite imediatamente o comando de solicitação de calibração externa.
2. **Given** um instrumento ativo com `agendamentoAutomatico = false` nas mesmas condições de prazo, **When** a rotina de monitoramento é executada, **Then** o sistema cria o agendamento com status `PENDENTE_APROVACAO` e NÃO dispara comando externo até que um usuário autorizado execute a ação de aprovação.
3. **Given** um agendamento em status `PENDENTE_APROVACAO`, **When** um instrumentador ou administrador da filial aprova o agendamento (podendo confirmar ou ajustar a empresa terceirizada e a data desejada), **Then** o status avança para `SOLICITACAO_ENVIADA`, o aprovador é registrado e o comando de solicitação externa é emitido.
4. **Given** um instrumento que já possui um agendamento em andamento (`PENDENTE_APROVACAO`, `SOLICITACAO_ENVIADA`, `AGENDADO_TERCEIRIZADA`, `AGUARDANDO_CERTIFICADO` ou `AGUARDANDO_VALIDACAO`), **When** a rotina de monitoramento roda novamente, **Then** nenhum agendamento duplicado é criado.
5. **Given** um usuário autorizado precisando calibrar um instrumento fora do ciclo regular (ex.: suspeita de desvio), **When** ele cria um agendamento manual informando instrumento, terceirizada e data prevista, **Then** o agendamento é criado (iniciando em `PENDENTE_APROVACAO` ou `SOLICITACAO_ENVIADA` conforme solicitado) respeitando a regra de unicidade de agendamento aberto por instrumento.

---

### User Story 3 - Orquestração da Saga e Recepção Automática de Certificados (Priority: P1)

Após o envio do comando de agendamento externo, o módulo precisa orquestrar as transições de estado com base nos retornos assíncronos da camada de integração: confirmar a reserva na terceirizada, tratar falhas com compensação/reenvio e recepcionar automaticamente o certificado emitido, atualizando o cronograma do instrumento.

**Why this priority**: É o coração da automação fim a fim — fecha o ciclo entre o agendamento enviado e o certificado retornado sem redigitação manual do número do certificado.

**Independent Test**: Pode ser testada simulando o recebimento de retornos `BookingSucceeded`, `BookingFailed` (com posterior reenvio) e `CertificateCollected`, verificando cada transição da máquina de estados, o encadeamento automático do certificado anterior, o recálculo da próxima calibração e a idempotência diante de mensagens repetidas.

**Acceptance Scenarios**:

1. **Given** um agendamento em `SOLICITACAO_ENVIADA`, **When** o sistema recebe a confirmação de reserva externa (`BookingSucceeded`) contendo o identificador externo da calibração, **Then** o agendamento registra esse identificador externo e avança para `AGENDADO_TERCEIRIZADA`.
2. **Given** um agendamento em `SOLICITACAO_ENVIADA`, **When** o sistema recebe uma notificação de falha de reserva (`BookingFailed`) com o motivo do erro, **Then** o agendamento transita para `FALHA_INTEGRACAO` registrando a justificativa da falha e permitindo que um usuário autorizado solicite reenvio (`reenviar`), retornando a `SOLICITACAO_ENVIADA`.
3. **Given** um agendamento em `AGENDADO_TERCEIRIZADA` ou `AGUARDANDO_CERTIFICADO`, **When** o sistema recebe a notificação de certificado coletado (`CertificateCollected`) contendo número do certificado, data de calibração, data de emissão, conformidade e referência do documento PDF, **Then** o sistema persiste um novo registro de Certificado com status `AGUARDANDO_VALIDACAO` (preenchendo automaticamente `numeroCertificadoAnterior` a partir do último certificado do instrumento), atualiza a `dataUltimaCalibracao`, recalcula `dataProximaCalibracao = dataCalibracao + periodicidadeDias` e move o agendamento para `AGUARDANDO_VALIDACAO`.
4. **Given** uma notificação externa já processada anteriormente (mesmo `eventId` ou certificado já registrado para aquele agendamento), **When** ela é entregue novamente, **Then** o sistema a ignora de forma idempotente sem duplicar certificados nem corromper o estado do agendamento.

---

### User Story 4 - Validação Técnica de Certificados, Rastreabilidade e Publicação de Conclusão (Priority: P2)

Após o recebimento do certificado, um instrumentador ou administrador autorizado precisa registrar a análise metrológica (erro máximo encontrado, ponto de maior erro, erro máximo aceitável, necessidade de correção e observações) e aprovar ou reprovar tecnicamente o certificado, encerrando o agendamento e emitindo a notificação de conclusão para futura integração com o ERP corporativo.

**Why this priority**: Garante que a decisão de qualidade industrial (aprovação/reprovação conforme tolerâncias da planilha `AN-NR-MAN-1001`) fique auditável com identificação do responsável técnico e dispare o evento de fechamento.

**Independent Test**: Pode ser testada validando um certificado em `AGUARDANDO_VALIDACAO` como `APROVADO` (ou `REPROVADO`), verificando o registro do responsável técnico, o encerramento do agendamento em `CONCLUIDO`, a consulta histórica de certificados do instrumento e a emissão do evento `CalibrationConcluded`.

**Acceptance Scenarios**:

1. **Given** um certificado em status `AGUARDANDO_VALIDACAO` pertencente à filial do usuário autenticado, **When** um instrumentador ou administrador submete a validação técnica com status (`APROVADO` ou `REPROVADO`), métricas metrológicas (`erroMaximoEncontrado`, `pontoMaiorErro`, `erro`, `erroMaximoAceitavel`, `requerCorrecao`) e observação opcional, **Then** o certificado registra o parecer, o identificador e nome do responsável pela validação e a data/hora da validação; o agendamento avança para `CONCLUIDO`; e uma notificação `CalibrationConcluded` é emitida.
2. **Given** múltiplos ciclos de calibração concluídos para um mesmo instrumento, **When** um usuário consulta o histórico de certificados filtrando por instrumento, departamento, status de validação ou número de certificado, **Then** o sistema retorna todos os certificados ordenados do mais recente ao mais antigo, preservando o encadeamento `numeroCertificadoAnterior → numeroCertificado`.

---

### Edge Cases

- O que acontece se um instrumento próximo do vencimento não tiver `terceirizadaPadraoId` configurada quando o job automático rodar? Mesmo que `agendamentoAutomatico = true`, o sistema MUST criar o agendamento em `PENDENTE_APROVACAO` (com observação indicando ausência de terceirizada padrão) em vez de enviar um comando incompleto para a integração externa.
- O que acontece se um instrumento for inativado enquanto possui um agendamento em `PENDENTE_APROVACAO`? A atualização do snapshot marca o instrumento como inativo, impedindo novos agendamentos; agendamentos ainda não enviados podem ser cancelados pelo usuário.
- O que acontece se um usuário tentar aprovar um agendamento que já está em `AGENDADO_TERCEIRIZADA` ou `CONCLUIDO`, ou tentar cancelar um agendamento já `CONCLUIDO`? O sistema MUST rejeitar a transição inválida de estado com erro claro de regra de negócio.
- O que acontece se um usuário tentar validar um certificado que já foi `APROVADO` ou `REPROVADO`? O sistema MUST bloquear nova alteração de parecer final para preservar a imutabilidade de auditoria.
- O que acontece quando um usuário de uma filial tenta consultar agendamentos, certificados ou aprovar calibrações de outra filial? O sistema MUST bloquear o acesso garantindo isolamento multi-filial.
- O que acontece se um certificado chegar com `dataCalibracao` ausente ou inválida? O sistema MUST rejeitar/tratar com erro estruturado mantendo consistência da data de vencimento.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O sistema MUST manter cópias locais de leitura (snapshots) de **Instrumentos**, **Departamentos**, **Empresas Terceirizadas** e **Instrumentadores**, atualizadas de forma assíncrona e idempotente a partir dos eventos de ciclo de vida dos demais módulos.
- **FR-002**: O sistema MUST permitir definir ou ajustar o cronograma inicial/base de um instrumento sincronizado (`dataUltimaCalibracao`, `dataProximaCalibracao`, `ultimoNumeroCertificado`), calculando automaticamente `dataProximaCalibracao = dataUltimaCalibracao + periodicidadeDias` quando não informada explicitamente.
- **FR-003**: O sistema MUST disponibilizar um **Painel de Vencimentos** paginado e filtrável por filial, departamento, situação em dias (`NO_PRAZO`, `CALIBRAR`, `ATRASADO`), criticidade e busca textual (TAG ou nome), calculando dinamicamente o status em dias com base na janela de antecedência configurada (padrão 30 dias).
- **FR-004**: O sistema MUST executar rotina periódica de monitoramento de vencimentos (e permitir disparo sob demanda por usuário autorizado) para identificar instrumentos ativos em situação `CALIBRAR` ou `ATRASADO` sem agendamento aberto.
- **FR-005**: O sistema MUST impedir a existência simultânea de mais de um agendamento aberto (não `CONCLUIDO` e não `CANCELADO`) para o mesmo instrumento.
- **FR-006**: Ao abrir agendamento pela rotina de monitoramento, o sistema MUST:
  - criar em `SOLICITACAO_ENVIADA` e emitir comando `BookExternalCalibrationCommand` se `agendamentoAutomatico = true` e houver terceirizada padrão ativa;
  - criar em `PENDENTE_APROVACAO` caso `agendamentoAutomatico = false` ou não haja terceirizada padrão definida.
- **FR-007**: O sistema MUST permitir criação manual avulsa de agendamento por `ADMINISTRADOR` ou `INSTRUMENTADOR` da filial, respeitando a unicidade de agendamento aberto por instrumento.
- **FR-008**: O sistema MUST permitir que `ADMINISTRADOR` ou `INSTRUMENTADOR` da filial aprove um agendamento em `PENDENTE_APROVACAO` (permitindo informar/alterar `terceirizadaId` e `dataPrevista`), registrando o aprovador, avançando para `SOLICITACAO_ENVIADA` e emitindo `BookExternalCalibrationCommand`.
- **FR-009**: O sistema MUST permitir cancelar agendamentos que ainda não estejam `CONCLUIDO` ou `CANCELADO`, registrando motivo de cancelamento.
- **FR-010**: O sistema MUST permitir reenviar um agendamento em `FALHA_INTEGRACAO`, retornando-o a `SOLICITACAO_ENVIADA` e reemitindo `BookExternalCalibrationCommand`.
- **FR-011**: O sistema MUST processar de forma idempotente os eventos de retorno da integração externa:
  - `BookingSucceeded`: grava `externalCalibrationId` (e `externalEquipmentId` se presente) e transita para `AGENDADO_TERCEIRIZADA`;
  - `BookingFailed`: grava `motivoFalha` e transita para `FALHA_INTEGRACAO` (compensação da Saga);
  - `CertificateCollected`: cria `CertificadoCalibracao` em `AGUARDANDO_VALIDACAO` (encadeando `numeroCertificadoAnterior`), atualiza `dataUltimaCalibracao`, `dataProximaCalibracao` e `ultimoNumeroCertificado` no snapshot do instrumento e transita o agendamento para `AGUARDANDO_VALIDACAO`.
- **FR-012**: O sistema MUST controlar estritamente a máquina de estados do agendamento, rejeitando transições inválidas com erro de regra de negócio.
- **FR-013**: O sistema MUST permitir que `ADMINISTRADOR` ou `INSTRUMENTADOR` da filial registre a validação técnica de um certificado em `AGUARDANDO_VALIDACAO`, informando decisão (`APROVADO` ou `REPROVADO`), `erroMaximoEncontrado`, `pontoMaiorErro`, `erro`, `erroMaximoAceitavel`, `requerCorrecao` e `observacao`, gravando o responsável técnico e data/hora de validação, encerrando o agendamento em `CONCLUIDO` e impedindo revalidação após encerramento.
- **FR-014**: Ao concluir a validação de um certificado, o sistema MUST emitir notificação estruturada `CalibrationConcluded` contendo dados do agendamento, instrumento, certificado e decisão de validação (contrato preparado para futura exportação ERP SAP).
- **FR-015**: O sistema MUST disponibilizar listagem paginada e consulta detalhada de agendamentos e certificados com filtros por filial, instrumento, departamento, status e número de certificado.
- **FR-016**: O sistema MUST exigir autenticação válida, aplicar isolamento multi-filial (exceto administrador global `-1`), expor verificação pública de disponibilidade operacional e retornar erros estruturados e padronizados.

### Key Entities *(include if feature involves data)*

- **InstrumentoSnapshot**: Cópia local de leitura do instrumento (`id`, `filialId`, `departamentoId`, `departamentoNome`, `terceirizadaPadraoId`, `tag`, `nome`, `localizacao`, `unidadeMedida`, `classificacao`, `equipamentoCritico`, `frequencia`, `periodicidadeDias`, `agendamentoAutomatico`, `ativo`) enriquecida com o cronograma de calibração gerenciado por este módulo (`dataUltimaCalibracao`, `dataProximaCalibracao`, `ultimoNumeroCertificado`).
- **DepartamentoSnapshot / TerceirizadaSnapshot / InstrumentadorSnapshot**: Cópias leves de leitura sincronizadas via eventos para consultas rápidas, exibição de nomes e rastreabilidade de aprovadores/validadores sem consultas síncronas a outros serviços.
- **AgendamentoCalibracao**: Instância do ciclo de calibração de um instrumento (`id`, `filialId`, `instrumentoId`, `terceirizadaId`, `tipoOrigem` — `AUTOMATICO`/`MANUAL`, `status`, `dataPrevista`, `aprovadoPorInstrumentadorId`, `aprovadoEm`, `externalCalibrationId`, `externalEquipmentId`, `motivoFalha`, `motivoCancelamento`, `observacao`, datas de auditoria).
- **CertificadoCalibracao**: Registro metrológico emitido pela terceirizada e validado internamente (`id`, `filialId`, `agendamentoId`, `instrumentoId`, `numeroCertificado`, `numeroCertificadoAnterior`, `dataCalibracao`, `dataEmissaoCertificado`, `conformidadeExterna`, `urlPdfExterno`, `erroMaximoEncontrado`, `pontoMaiorErro`, `erro`, `erroMaximoAceitavel`, `unidadeMedida`, `requerCorrecao`, `statusValidacao` — `AGUARDANDO_VALIDACAO`/`APROVADO`/`REPROVADO`, `validadoPorInstrumentadorId`, `validadoPorNome`, `validadoEm`, `observacao`, datas de auditoria).
- **EventoProcessado**: Registro de controle de idempotência (`eventId`, `eventType`, `processedAt`) garantindo que eventos reentregues não sejam aplicados duas vezes.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos instrumentos ativos com calibração vencendo na janela de aviso ou atrasados são detectados automaticamente pela rotina de monitoramento sem criação de agendamentos duplicados.
- **SC-002**: 100% das transições da Saga (envio automático/manual → confirmação ou falha/reenvio → recepção do certificado → validação técnica → conclusão) preservam consistência de estado e recalculam corretamente a próxima data de calibração.
- **SC-003**: 100% dos certificados coletados têm seu histórico encadeado (`numeroCertificadoAnterior → numeroCertificado`) e preservam rastreabilidade imutável do responsável pela validação após encerramento.
- **SC-004**: 100% dos cenários de aceitação das User Stories 1 a 4 (incluindo idempotência de eventos repetidos, bloqueio de duplicidade, transições inválidas e isolamento multi-filial) passam integralmente em testes automatizados.
- **SC-005**: A verificação pública de disponibilidade do serviço responde em menos de 1 segundo em ambiente local.

## Assumptions

- A janela padrão de antecedência para classificar um instrumento como `CALIBRAR` e disparar o monitoramento é `30` dias (configurável por propriedade no módulo; futura sincronização dinâmica com parâmetros do `equipment-service` pode ser adicionada sem quebrar contratos).
- Caso um instrumento sincronizado ainda não possua `dataProximaCalibracao` definida (recém-criado sem histórico informado), ele aparece no painel com indicação de cronograma pendente (`SEM_CRONOGRAMA`) e não entra na varredura automática até que a data-base seja configurada ou seja aberto um agendamento manual.
- O download binário do PDF do certificado continua sob responsabilidade do módulo de integração (`004-integracao-terceirizada`) ou da URL de referência armazenada em `urlPdfExterno`; o `scheduling-service` armazena os metadados metrológicos e a referência do arquivo.
- A autenticação de requisições neste serviço seguirá o mesmo modelo stateless adotado no `equipment-service` (validando credenciais emitidas pelo `iam-service` sem acesso ao banco de identidade).
