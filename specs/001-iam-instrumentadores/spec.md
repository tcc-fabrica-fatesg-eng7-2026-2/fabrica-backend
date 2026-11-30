# Feature Specification: Gestão de Identidade e Cadastro de Instrumentadores

**Feature Branch**: `001-iam-instrumentadores`

**Created**: 2026-11-29

**Status**: Draft

**Input**: User description: "Desenvolver a gestão de identidade, autenticação, controle de acesso por perfil e filial, verificação de disponibilidade e cadastro completo de instrumentadores para o sistema de automação de calibração de instrumentos industriais."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Cadastro e Gestão de Instrumentadores (Priority: P1)

Um administrador da unidade fabril precisa cadastrar, consultar, filtrar, atualizar e inativar os instrumentadores responsáveis pelas operações de calibração na fábrica, mantendo registro completo de identificação funcional (nome completo, matrícula, e-mail, telefone, login de acesso, perfil e filial de atuação).

**Why this priority**: O cadastro de instrumentadores é pré-requisito operacional para identificar quem acessa a plataforma, quem aprova agendamentos de calibração e quem valida certificados recebidos da empresa terceirizada.

**Independent Test**: Pode ser testada integralmente cadastrando um novo instrumentador como administrador, listando-o por filial e status, atualizando seus dados de contato/perfil e inativando seu cadastro, verificando que o histórico é preservado e todas as validações de unicidade são respeitadas.

**Acceptance Scenarios**:

1. **Given** um administrador autenticado com acesso à filial informada, **When** ele solicita o cadastro de um novo instrumentador com nome completo, matrícula única, e-mail único, login único, senha válida, perfil e filial, **Then** o sistema cria o cadastro como ativo, oculta a senha em qualquer retorno e exibe os dados cadastrados com um identificador único.
2. **Given** um administrador autenticado e instrumentadores cadastrados em uma ou mais filiais, **When** ele consulta a listagem de instrumentadores filtrando por filial, status (ativo/inativo) ou termo de busca (nome, matrícula ou e-mail), **Then** o sistema retorna apenas os registros compatíveis com os filtros e dentro do escopo de filiais permitidas ao solicitante.
3. **Given** um instrumentador já cadastrado e um administrador autenticado, **When** o administrador atualiza nome, telefone, e-mail, perfil ou filial do instrumentador, **Then** as alterações são persistidas mantendo a integridade de unicidade de login, e-mail e matrícula.
4. **Given** um instrumentador ativo e um administrador autenticado, **When** o administrador solicita a inativação desse instrumentador, **Then** o cadastro passa ao status inativo sem apagar seu histórico, impedindo novos acessos desse usuário ao sistema.
5. **Given** um administrador tentando cadastrar ou alterar um instrumentador com login, e-mail ou matrícula já utilizados por outro cadastro, **When** a operação é submetida, **Then** o sistema rejeita a solicitação com mensagem clara indicando qual campo está duplicado.

---

### User Story 2 - Autenticação, Renovação de Sessão e Controle de Acesso (Priority: P1)

Administradores e instrumentadores ativos precisam acessar o sistema com seu login e senha, renovar sua sessão ativa sem precisar reinserir credenciais durante a jornada de trabalho e ter suas permissões aplicadas conforme seu perfil (Administrador ou Instrumentador) e sua filial de atuação.

**Why this priority**: Sem controle de autenticação, renovação de sessão e isolamento por perfil/filial, o cadastro de instrumentadores e os demais módulos do sistema não podem operar com segurança e rastreabilidade para auditorias industriais.

**Independent Test**: Pode ser testada independentemente realizando autenticação com credenciais válidas, renovando a sessão, tentando autenticar com senha incorreta ou usuário inativo, e validando que um usuário com perfil Instrumentador não consegue criar, alterar ou inativar outros cadastros.

**Acceptance Scenarios**:

1. **Given** um usuário ativo com login e senha válidos, **When** ele solicita autenticação no sistema, **Then** o sistema concede credencial de acesso temporária e credencial de renovação de sessão contendo sua identificação, perfil e filial de atuação.
2. **Given** um usuário com credencial de renovação válida e cadastro ativo, **When** ele solicita a renovação da sessão, **Then** o sistema emite novas credenciais de acesso e renovação válidas.
3. **Given** um usuário inativo ou credenciais incorretas (login inexistente ou senha inválida), **When** tenta autenticar ou renovar sessão, **Then** o sistema recusa o acesso com erro claro de autenticação sem expor informações sensíveis.
4. **Given** um usuário autenticado com perfil Instrumentador, **When** ele tenta cadastrar, editar ou inativar outro instrumentador, **Then** o sistema bloqueia a operação informando falta de permissão.
5. **Given** um administrador restrito a uma filial específica, **When** ele tenta visualizar ou alterar um instrumentador pertencente a outra filial, **Then** o sistema bloqueia a operação preservando o isolamento entre filiais.

---

### User Story 3 - Consulta de Perfil Próprio e Verificação de Disponibilidade (Priority: P2)

Um usuário autenticado precisa visualizar seus próprios dados cadastrais, perfil e filial de atuação para confirmação de sessão na interface, e a interface cliente precisa verificar publicamente se o módulo de identidade está operante antes de exibir telas de acesso.

**Why this priority**: Garante experiência confiável para o usuário final e permite diagnóstico rápido de disponibilidade durante operação e demonstrações do sistema, sem bloquear o MVP de cadastro e login.

**Independent Test**: Pode ser testada consultando o indicador público de disponibilidade sem autenticação e, após login, consultando os dados do próprio usuário autenticado e verificando que nenhuma informação sigilosa (como senha) é retornada.

**Acceptance Scenarios**:

1. **Given** qualquer cliente não autenticado, **When** ele consulta a disponibilidade do serviço de identidade, **Then** o sistema responde imediatamente confirmando estado operacional ativo.
2. **Given** um usuário autenticado (Administrador ou Instrumentador), **When** ele consulta seu próprio perfil, **Then** o sistema retorna seus dados cadastrais atualizados (identificador, nome, matrícula, e-mail, telefone, login, perfil, filial e status) sem expor a senha.

---

### User Story 4 - Publicação de Alterações de Instrumentadores para Demais Módulos (Priority: P3)

Sempre que um instrumentador for criado, atualizado ou inativado, o sistema deve disponibilizar uma notificação de mudança de estado para que outros módulos (como agendamentos e validação de certificados) mantenham cópias atualizadas de referência dos responsáveis técnicos.

**Why this priority**: Permite desacoplamento entre o cadastro de identidades e o fluxo de agendamento/certificação, garantindo que nomes e status dos responsáveis técnicos fiquem sincronizados sem consultas diretas entre domínios.

**Independent Test**: Pode ser testada executando criação, edição e inativação de um instrumentador e verificando que cada operação gera uma notificação estruturada contendo identificador, nome, matrícula, e-mail, filial, perfil, status e carimbo temporal da alteração.

**Acceptance Scenarios**:

1. **Given** um administrador autenticado, **When** ele cadastra um novo instrumentador com sucesso, **Then** uma notificação de criação é emitida com os dados públicos do instrumentador (sem credenciais ou senha).
2. **Given** um instrumentador existente, **When** seus dados são atualizados ou seu cadastro é inativado, **Then** uma notificação correspondente de atualização ou inativação é emitida refletindo o novo estado.

---

### Edge Cases

- O que acontece quando um administrador tenta inativar o próprio cadastro ou o último administrador ativo do sistema? O sistema MUST impedir a inativação do próprio usuário autenticado e impedir que o sistema fique sem nenhum administrador ativo.
- O que acontece quando um usuário envia campos obrigatórios em branco, formato de e-mail inválido ou senha abaixo do tamanho mínimo? O sistema MUST rejeitar a requisição listando cada campo inválido e o motivo específico.
- O que acontece quando um instrumentador é inativado enquanto ainda possui uma sessão ativa? Qualquer tentativa subsequente de renovar sessão ou realizar operações autenticadas MUST ser recusada.
- O que acontece quando um administrador global (com acesso a todas as filiais) cria ou consulta instrumentadores? Ele MUST conseguir operar em qualquer filial informada; já um administrador vinculado a uma única filial só pode operar na própria filial.
- O que acontece se um login existente tentar ser recadastrado diferenciando apenas maiúsculas/minúsculas (ex.: `Joao.Silva` vs. `joao.silva`)? A comparação de unicidade de login e e-mail MUST ser insensível a maiúsculas/minúsculas (*case-insensitive*) para evitar duplicidade ambígua.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O sistema MUST permitir que administradores cadastrem instrumentadores informando nome completo, matrícula funcional, e-mail, login, senha inicial, perfil (`ADMINISTRADOR` ou `INSTRUMENTADOR`), filial de atuação e telefone (opcional).
- **FR-002**: O sistema MUST garantir unicidade de login (insensível a maiúsculas/minúsculas), e-mail (insensível a maiúsculas/minúsculas) e matrícula funcional em toda a base de cadastros.
- **FR-003**: O sistema MUST validar formato de e-mail, presença dos campos obrigatórios e política mínima de senha (mínimo de 6 caracteres) no cadastro e na atualização de senha.
- **FR-004**: O sistema MUST permitir a listagem paginada de instrumentadores com filtros opcionais por filial, status (`ativo`/`inativo`), perfil e busca textual (por nome, matrícula ou e-mail).
- **FR-005**: O sistema MUST permitir a consulta detalhada de um instrumentador por identificador único, respeitando o isolamento de filial do solicitante.
- **FR-006**: O sistema MUST permitir que administradores atualizem os dados cadastrais de um instrumentador (nome, matrícula, e-mail, telefone, perfil, filial e, opcionalmente, redefinição de senha), preservando todas as regras de unicidade.
- **FR-007**: O sistema MUST realizar a desativação de instrumentadores exclusivamente por inativação lógica (`ativo = false`), preservando os registros para rastreabilidade histórica de auditorias de calibração.
- **FR-008**: O sistema MUST impedir que um administrador inative a própria conta ou inative o último administrador ativo do sistema.
- **FR-009**: O sistema MUST autenticar usuários ativos por meio de login e senha, emitindo credencial temporária de acesso e credencial de renovação de sessão, e recusar autenticação para credenciais inválidas ou contas inativas.
- **FR-010**: O sistema MUST permitir a renovação de sessão mediante credencial de renovação válida pertencente a um usuário ativo.
- **FR-011**: O sistema MUST proteger senhas de forma irreversível no armazenamento e NUNCA retornar senhas ou hashes em respostas de consulta, erros ou notificações.
- **FR-012**: O sistema MUST aplicar controle de acesso baseado em perfis: apenas usuários com perfil `ADMINISTRADOR` podem criar, alterar ou inativar cadastros; usuários com perfil `INSTRUMENTADOR` podem consultar o próprio perfil e listar instrumentadores ativos da própria filial.
- **FR-013**: O sistema MUST aplicar isolamento multi-filial: usuários vinculados a uma filial específica só podem acessar dados da sua filial; administradores globais (sem restrição de filial) podem gerenciar cadastros de qualquer filial.
- **FR-014**: O sistema MUST disponibilizar consulta ao perfil do usuário atualmente autenticado.
- **FR-015**: O sistema MUST disponibilizar verificação pública de disponibilidade operacional do serviço de identidade.
- **FR-016**: O sistema MUST inicializar automaticamente uma conta administrativa padrão em ambiente recém-provisionado caso não exista nenhum administrador cadastrado, permitindo o primeiro acesso seguro ao sistema.
- **FR-017**: O sistema MUST emitir notificação estruturada de ciclo de vida sempre que um instrumentador for criado, atualizado ou inativado, contendo apenas dados públicos do cadastro (sem senha ou credenciais) e metadados de rastreamento.
- **FR-018**: O sistema MUST retornar mensagens de erro padronizadas, claras e acionáveis para falhas de validação, autenticação, autorização, conflito de duplicidade e recurso não encontrado.

### Key Entities *(include if feature involves data)*

- **Instrumentador (Usuário do Sistema)**: Representa qualquer pessoa autorizada a operar o sistema de gestão de calibrações (seja no papel técnico de Instrumentador ou no papel de Administrador). Atributos principais: identificador único, nome completo, matrícula funcional, e-mail, telefone, login, credencial de senha protegida, perfil de acesso (`ADMINISTRADOR` ou `INSTRUMENTADOR`), identificador da filial de atuação (ou indicador global para administrador multi-filial), status ativo/inativo, data de criação e data da última atualização.
- **Sessão Autenticada**: Representa o par de credenciais temporárias (acesso e renovação) associado a um usuário ativo, carregando sua identidade, perfil e escopo de filial.
- **Notificação de Ciclo de Vida do Instrumentador**: Registro estruturado emitido a outros domínios sempre que um cadastro é criado, atualizado ou inativado, contendo identificador do evento, tipo da operação, carimbo temporal, identificador do instrumentador, nome completo, matrícula, e-mail, perfil, filial e status ativo/inativo.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Administradores conseguem concluir o cadastro completo de um novo instrumentador em menos de 1 minuto, com validação imediata de campos obrigatórios e duplicidades.
- **SC-002**: 100% das tentativas de acesso não autenticado, com credenciais inválidas, por usuário inativo ou sem perfil/filial autorizados são bloqueadas sem vazamento de dados sensíveis.
- **SC-003**: 100% dos cenários de aceitação definidos nas User Stories 1 a 4 (incluindo casos de borda de unicidade, inativação lógica, proteção do último administrador e isolamento por filial) são verificados por testes automatizados passando integralmente.
- **SC-004**: 100% das alterações de cadastro (criação, edição e inativação) preservam o histórico do instrumentador e produzem a notificação de ciclo de vida correspondente sem exposição de senha.
- **SC-005**: A verificação de disponibilidade do serviço responde com confirmação operacional em menos de 1 segundo em ambiente local de desenvolvimento e demonstração.

## Assumptions

- O cadastro formal de **Filiais** será mantido pelo módulo de equipamentos (`002-cadastros-equipamentos`); na Spec `001`, o identificador de filial (`filialId`) é armazenado como referência lógica validada pelo escopo de permissão (sendo o valor especial `-1` reservado para administradores globais multi-filial, mantendo compatibilidade com o comportamento já existente no sistema).
- Para manter coerência terminológica com o domínio industrial da planilha e da Fábrica, o perfil técnico é denominado `INSTRUMENTADOR` e o perfil administrativo `ADMINISTRADOR` (com estratégia de compatibilidade/migração em relação aos nomes anteriores `INSTRUMENTISTA`/`ADM` definida na fase de planejamento técnico).
- A recuperação de senha por e-mail (fluxo "esqueci minha senha") e autenticação em dois fatores (MFA) estão fora do escopo acadêmico da v1; redefinições de senha são realizadas por um administrador.
- A revogação imediata de credenciais de acesso antes do tempo de expiração (blacklist distribuída) fica fora do escopo da v1, sendo garantido o bloqueio imediato no fluxo de renovação de sessão e na consulta ao estado ativo do usuário quando aplicável.
- A validação de senhas fortes complexas (símbolos especiais obrigatórios) pode ser flexibilizada para o mínimo de 6 caracteres no escopo acadêmico, facilitando testes manuais e demonstração à banca sem abrir mão da proteção irreversível no armazenamento.
