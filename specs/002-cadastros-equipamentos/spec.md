# Feature Specification: Cadastros de Filiais, Departamentos/Áreas, Terceirizadas e Instrumentos

**Feature Branch**: `002-cadastros-equipamentos`

**Created**: 2026-11-29

**Status**: Draft

**Input**: User description: "Desenvolver o domínio central de cadastros industriais do sistema de calibração: filiais, departamentos/áreas dos instrumentos, empresas terceirizadas de metrologia, instrumentos de medição completos conforme a planilha AN-NR-MAN-1001, parâmetros operacionais e notificações de ciclo de vida para os demais módulos."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Cadastro e Gestão de Filiais e Departamentos/Áreas (Priority: P1)

Um administrador precisa cadastrar, consultar, atualizar e inativar unidades fabris (Filiais) e seus respectivos Departamentos/Áreas operacionais (como `LABORATÓRIO`, `ATOMATADOS`, `CEREAIS`, `MOAGEM`, `UTILIDADES`, `ALMOXARIFADO`, `LOGÍSTICA` e `INSTRUMENTAÇÃO`), estabelecendo a estrutura organizacional onde os instrumentos ficam instalados.

**Why this priority**: Nenhum instrumento industrial pode ser rastreado corretamente sem estar vinculado a uma filial e a um departamento/área padronizado; substituir texto livre por um cadastro formal elimina grafias divergentes e permite filtros confiáveis por setor.

**Independent Test**: Pode ser testada integralmente cadastrando uma filial com CNPJ único, criando departamentos vinculados a essa filial, listando departamentos por filial e status, atualizando nomes/descrições e tentando inativar um departamento com e sem instrumentos ativos vinculados.

**Acceptance Scenarios**:

1. **Given** um administrador global autenticado, **When** ele cadastra uma filial com nome, CNPJ único e endereço, **Then** a filial é registrada como ativa com identificador único e fica disponível para associação de departamentos e instrumentos.
2. **Given** um administrador autenticado com acesso a uma filial ativa, **When** ele cadastra um departamento/área com nome (e código/descrição opcionais) vinculado àquela filial, **Then** o departamento é criado como ativo, impedindo duplicidade de nome dentro da mesma filial (insensível a maiúsculas/minúsculas).
3. **Given** usuários autenticados (administradores ou instrumentadores), **When** consultam a listagem de departamentos filtrando por filial, status ou termo de busca, **Then** o sistema retorna apenas os departamentos pertencentes às filiais autorizadas ao solicitante.
4. **Given** um departamento ativo sem instrumentos ativos vinculados, **When** um administrador solicita sua inativação, **Then** o departamento passa ao status inativo preservando o histórico; se houver instrumentos ativos vinculados, o sistema bloqueia a inativação informando a quantidade de vínculos ativos.

---

### User Story 2 - Cadastro e Gestão de Instrumentos de Medição (Priority: P1)

Administradores e instrumentadores autorizados precisam cadastrar, listar com filtros avançados, consultar detalhes, atualizar e inativar logicamente os instrumentos de medição da fábrica (termômetros, pHmetros, calibres, condutivímetros, manômetros, balanças e similares), registrando todos os atributos técnicos e regulatórios atualmente controlados na planilha `AN-NR-MAN-1001`.

**Why this priority**: O catálogo estruturado de instrumentos é o núcleo do sistema; sem ele não é possível monitorar prazos de calibração, disparar agendamentos automáticos ou rastrear certificados.

**Independent Test**: Pode ser testada cadastrando instrumentos completos (semestrais e anuais, críticos e não críticos, automáticos e manuais), filtrando por filial, departamento, classificação, frequência, terceirizada e texto livre, atualizando atributos técnicos e inativando logicamente um instrumento preservando seu histórico.

**Acceptance Scenarios**:

1. **Given** uma filial ativa, um departamento ativo pertencente a essa filial e uma empresa terceirizada ativa, **When** um usuário autorizado cadastra um instrumento informando TAG única na filial, nome do instrumento, departamento, localização, faixa de medição (range), faixa de uso, unidade de medida, classificação regulatória, criticidade, frequência/periodicidade em dias, terceirizada padrão e flag de agendamento automático (além dos campos opcionais etiqueta anterior, cor da etiqueta, equipamento associado, descrição, nº SAP e nº do plano), **Then** o instrumento é persistido como ativo com identificador único.
2. **Given** instrumentos cadastrados em diferentes departamentos e frequências, **When** um usuário consulta a listagem paginada filtrando por filial, departamento, empresa terceirizada, classificação (`PCC`, `PPRO`, `NORMA`, `CONTROLE`), indicador de criticidade, frequência (`SEMESTRAL`, `ANUAL`, `PERSONALIZADA`), status ativo/inativo ou busca textual (TAG, nome, localização ou nº SAP), **Then** o sistema retorna apenas os registros correspondentes dentro do escopo de filial do solicitante.
3. **Given** um instrumento ativo já cadastrado, **When** um usuário autorizado atualiza seus dados (como realocação para outro departamento da mesma filial, alteração de periodicidade, troca de terceirizada padrão ou ativação de agendamento automático), **Then** as alterações são validadas (incluindo consistência entre range e faixa de uso e unicidade da TAG na filial) e persistidas.
4. **Given** um instrumento ativo, **When** um administrador solicita sua inativação, **Then** o instrumento passa ao status inativo (exclusão lógica), preservando integralmente seus dados para auditorias históricas e impedindo novos agendamentos.
5. **Given** uma tentativa de cadastrar ou alterar um instrumento com TAG já existente na mesma filial, departamento de outra filial, periodicidade não positiva ou limite inicial maior que o limite final (range ou faixa de uso), **Then** o sistema rejeita a operação listando os campos inválidos ou conflitantes.

---

### User Story 3 - Cadastro e Gestão de Empresas Terceirizadas de Metrologia (Priority: P2)

Administradores precisam cadastrar, consultar, atualizar e inativar empresas terceirizadas prestadoras de serviço de calibração (como Suporty e Toledo), armazenando razão social/nome fantasia, CNPJ único, dados de contato e identificador externo de integração.

**Why this priority**: Cada instrumento precisa apontar para a empresa terceirizada responsável por sua calibração; ter esse cadastro formal garante rastreabilidade contratual e prepara os metadados necessários para o módulo de integração externa.

**Independent Test**: Pode ser testada cadastrando empresas terceirizadas com CNPJ único, listando e filtrando por status ou busca textual, atualizando dados de contato/código externo e inativando logicamente uma empresa sem afetar registros históricos.

**Acceptance Scenarios**:

1. **Given** um administrador autenticado, **When** ele cadastra uma empresa terceirizada com nome, CNPJ único (normalizado apenas dígitos), e-mail/telefone de contato opcionais e identificador externo opcional, **Then** a empresa é criada como ativa e pode ser vinculada a instrumentos.
2. **Given** uma tentativa de cadastrar ou atualizar uma empresa terceirizada com CNPJ já registrado ou formato inválido, **When** a solicitação é enviada, **Then** o sistema rejeita a operação com erro estruturado de conflito ou validação.
3. **Given** um administrador autenticado, **When** ele inativa uma empresa terceirizada que não possui instrumentos ativos vinculados como padrão, **Then** a empresa passa ao status inativo; caso existam instrumentos ativos vinculados, o sistema impede a inativação até que sejam reatribuídos.

---

### User Story 4 - Parâmetros Operacionais e Notificações de Ciclo de Vida para Outros Módulos (Priority: P2)

Administradores precisam consultar e configurar parâmetros operacionais globais ou por filial (como dias de antecedência para aviso de vencimento e tipo padrão de certificado), e todas as operações de criação, atualização e inativação de instrumentos, departamentos, empresas terceirizadas e filiais devem emitir notificações estruturadas para os demais módulos do sistema.

**Why this priority**: Os módulos de agendamento e identidade dependem de cópias sincronizadas e de parâmetros operacionais consistentes; emitir notificações para **todos** os instrumentos (tanto automáticos quanto manuais) corrige a falha crítica da implementação anterior e viabiliza o monitoramento completo de vencimentos.

**Independent Test**: Pode ser testada configurando um parâmetro global e uma sobrescrita por filial (verificando precedência da filial sobre o global), e executando criação/atualização/inativação de instrumento, departamento, terceirizada e filial verificando a emissão das respectivas notificações estruturadas.

**Acceptance Scenarios**:

1. **Given** parâmetros operacionais padrão inicializados (como `DIAS_ANTECEDENCIA_AVISO = 30`), **When** um administrador define um valor específico para uma filial (ex.: `45` dias), **Then** consultas para aquela filial retornam `45` enquanto outras filiais continuam recebendo o valor global `30`.
2. **Given** qualquer instrumento (com `agendamentoAutomatico = true` ou `false`), **When** ele é criado, atualizado ou inativado com sucesso, **Then** uma notificação estruturada de ciclo de vida é emitida contendo identificador, filial, departamento, terceirizada padrão, TAG, nome, periodicidade, criticidade, flag de agendamento automático e status ativo.
3. **Given** uma filial, um departamento ou uma empresa terceirizada, **When** o registro é criado, atualizado ou inativado, **Then** uma notificação estruturada correspondente é emitida para manter sincronizados os demais módulos do ecossistema.

---

### Edge Cases

- O que acontece se um instrumento for cadastrado com `frequencia = SEMESTRAL` ou `ANUAL` sem informar `periodicidadeDias` manualmente? O sistema MUST preencher automaticamente `180` dias para `SEMESTRAL` e `365` dias para `ANUAL`; para `PERSONALIZADA`, o usuário MUST informar um número inteiro positivo de dias (entre `1` e `3650`).
- O que acontece quando `rangeInicial > rangeFinal` ou `faixaUsoInicial > faixaUsoFinal`? O sistema MUST rejeitar a operação com erro de validação indicando a inconsistência numérica.
- O que acontece quando duas filiais distintas possuem um instrumento com a mesma TAG ou um departamento com o mesmo nome (ex.: `LABORATÓRIO` na Filial Nerópolis e `LABORATÓRIO` na Filial Goiânia)? O sistema MUST permitir, pois a unicidade de TAG de instrumento e nome de departamento é por filial (`filialId`), enquanto CNPJ de Filial e CNPJ de Terceirizada são únicos globalmente.
- O que acontece quando um usuário tenta vincular um instrumento a um departamento inativo, a um departamento pertencente a outra filial ou a uma empresa terceirizada inativa? O sistema MUST rejeitar a operação com erro de regra de negócio explicando a incompatibilidade.
- O que acontece quando um usuário tenta acessar ou alterar instrumentos/departamentos de uma filial à qual não pertence? O sistema MUST negar o acesso preservando o isolamento multi-filial.
- Como o sistema lida com a verificação pública de disponibilidade do módulo? Deve expor um ponto de verificação de saúde operacional público respondendo estado ativo sem exigir autenticação.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: O sistema MUST permitir que administradores globais cadastrem, listem, consultem, atualizem e inativem logicamente **Filiais** com nome, CNPJ único (14 dígitos numéricos), endereço e status ativo/inativo.
- **FR-002**: O sistema MUST permitir que administradores cadastrem, listem, consultem, atualizem e inativem logicamente **Departamentos/Áreas** vinculados a uma filial ativa, garantindo unicidade de nome (insensível a maiúsculas/minúsculas) dentro da mesma filial.
- **FR-003**: O sistema MUST impedir a inativação de uma Filial que possua departamentos ou instrumentos ativos, bem como a inativação de um Departamento que possua instrumentos ativos vinculados.
- **FR-004**: O sistema MUST permitir que administradores cadastrem, listem, consultem, atualizem e inativem logicamente **Empresas Terceirizadas** com nome, CNPJ único (14 dígitos numéricos), e-mail/telefone opcionais, código de referência externa opcional e status ativo/inativo.
- **FR-005**: O sistema MUST impedir a inativação de uma Empresa Terceirizada que esteja vinculada como padrão em algum instrumento ativo.
- **FR-006**: O sistema MUST permitir que usuários autorizados (`ADMINISTRADOR` e `INSTRUMENTADOR` dentro da sua filial) cadastrem e atualizem **Instrumentos**, e que apenas `ADMINISTRADOR` os inative logicamente.
- **FR-007**: O cadastro de **Instrumento** MUST suportar os campos mapeados da planilha `AN-NR-MAN-1001`: identificador único, `filialId`, `departamentoId`, `terceirizadaPadraoId`, `tag` (única por filial, insensível a maiúsculas/minúsculas), `tagAnterior` (opcional), `corEtiqueta` (opcional: `VERMELHA`, `VERDE`, `BRANCA`, `PLAQUETA` ou texto livre padronizado), `nome` (tipo/nome do instrumento), `localizacao`, `equipamentoAssociado` (opcional), `descricao` (opcional), `rangeInicial`, `rangeFinal`, `faixaUsoInicial`, `faixaUsoFinal`, `unidadeMedida`, `classificacao` (`PCC`, `PPRO`, `NORMA`, `CONTROLE`), `equipamentoCritico` (booleano), `frequencia` (`SEMESTRAL`, `ANUAL`, `PERSONALIZADA`), `periodicidadeDias` (inteiro positivo), `numeroSap` (opcional), `numeroPlano` (opcional), `agendamentoAutomatico` (booleano), `ativo` (booleano) e datas de auditoria.
- **FR-008**: O sistema MUST derivar automaticamente `periodicidadeDias = 180` para `SEMESTRAL` e `365` para `ANUAL` quando não informado explicitamente, e exigir `periodicidadeDias` entre `1` e `3650` para `PERSONALIZADA`.
- **FR-009**: O sistema MUST validar que `rangeInicial <= rangeFinal` (quando ambos informados) e `faixaUsoInicial <= faixaUsoFinal` (quando ambos informados), rejeitando intervalos invertidos.
- **FR-010**: O sistema MUST garantir que, ao criar ou atualizar um instrumento, o departamento informado exista, esteja ativo e pertença à mesma filial do instrumento, e que a empresa terceirizada padrão (quando informada) exista e esteja ativa.
- **FR-011**: O sistema MUST oferecer listagem paginada de instrumentos com filtros combináveis por `filialId`, `departamentoId`, `terceirizadaPadraoId`, `classificacao`, `equipamentoCritico`, `frequencia`, `agendamentoAutomatico`, `ativo` e busca textual (`q` em TAG, nome, localização, equipamento associado ou nº SAP).
- **FR-012**: O sistema MUST suportar consulta e atualização de **Parâmetros Operacionais** (metadados + valores globais com sobrescrita opcional por filial), aplicando precedência do valor da filial sobre o valor global e inicializando parâmetros padrão essenciais (como `DIAS_ANTECEDENCIA_AVISO = 30`).
- **FR-013**: O sistema MUST exigir autenticação válida para todas as operações de negócio, aplicando RBAC (`ADMINISTRADOR` e `INSTRUMENTADOR`) e isolamento estrito por `filialId` (exceto administrador global com `filialId = -1`).
- **FR-014**: O sistema MUST emitir notificações estruturadas de ciclo de vida sempre que houver criação, atualização ou inativação de:
  - **Instrumentos** (para TODOS os instrumentos, independentemente de `agendamentoAutomatico` ser verdadeiro ou falso);
  - **Departamentos/Áreas**;
  - **Empresas Terceirizadas**;
  - **Filiais**.
- **FR-015**: O sistema MUST disponibilizar verificação pública de disponibilidade operacional do serviço de equipamentos.
- **FR-016**: O sistema MUST retornar respostas de erro estruturadas, consistentes e acionáveis para falhas de validação, conflitos de unicidade, violações de vínculo referencial, autenticação, autorização e recursos inexistentes.

### Key Entities *(include if feature involves data)*

- **Filial**: Unidade fabril da organização (ex.: Fábrica Nerópolis). Atributos: identificador único, nome, CNPJ único, endereço, status ativo/inativo, datas de criação/atualização.
- **Departamento (Área/Setor)**: Setor operacional vinculado a uma Filial (ex.: `LABORATÓRIO`, `ATOMATADOS`, `CEREAIS`, `MOAGEM`, `UTILIDADES`, `ALMOXARIFADO`, `LOGÍSTICA`, `INSTRUMENTAÇÃO`). Atributos: identificador único, filial vinculada, nome (único por filial), código opcional, descrição opcional, status ativo/inativo, datas de criação/atualização.
- **Empresa Terceirizada**: Laboratório/empresa credenciada para execução de calibrações (ex.: Suporty, Toledo). Atributos: identificador único, nome, CNPJ único, e-mail de contato, telefone de contato, código de referência externa, status ativo/inativo, datas de criação/atualização.
- **Instrumento**: Equipamento/instrumento de medição sujeito a calibração periódica. Atributos: identificador único, filial, departamento, terceirizada padrão, TAG (única por filial), etiqueta anterior, cor da etiqueta, nome, localização, equipamento associado, descrição, range inicial/final, faixa de uso inicial/final, unidade de medida, classificação regulatória, criticidade, frequência, periodicidade em dias, nº SAP, nº plano, flag de agendamento automático, status ativo/inativo, datas de criação/atualização.
- **Parâmetro Operacional**: Definição de metadado (`chave`, descrição, tipo de valor, escopo global/por filial) e valores associados (global ou específico por filial) utilizados para regras de negócio configuráveis.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos atributos operacionais de cadastro presentes na planilha `AN-NR-MAN-1001 v 07` (identificação, área/departamento, faixa de medição, criticidade, frequência, SAP/Plano e terceirizada) são representáveis e consultáveis no sistema sem necessidade de campos improvisados.
- **SC-002**: Usuários autorizados conseguem cadastrar um novo instrumento completo e localizá-lo via filtros combinados (departamento, TAG ou criticidade) em menos de 1 minuto.
- **SC-003**: 100% das tentativas de violação de integridade (TAG duplicada na filial, CNPJ duplicado, departamento de outra filial, intervalos invertidos, inativação de departamento/terceirizada com instrumentos ativos ou acesso fora da filial) são bloqueadas com erro claro e sem corrupção de dados.
- **SC-004**: 100% das mutações (criação, atualização e inativação) de instrumentos (automáticos e manuais), departamentos, terceirizadas e filiais geram a notificação de ciclo de vida correspondente para consumo pelos demais módulos.
- **SC-005**: 100% dos cenários de aceitação das User Stories 1 a 4 são verificados por testes automatizados passando integralmente, e a verificação pública de disponibilidade responde em menos de 1 segundo em ambiente local.

## Assumptions

- A autenticação de requisições neste serviço validará credenciais emitidas pelo módulo de identidade (`001-iam-instrumentadores`), utilizando os atributos de identidade, perfil (`ADMINISTRADOR`/`INSTRUMENTADOR`) e `filialId` contidos na credencial autenticada, sem acoplamento de banco de dados entre os serviços.
- As colunas da planilha `AN-NR-MAN-1001` relativas à execução histórica de calibrações e certificados (`DATA DE CALIBRAÇÃO`, `DATA CALIBRAÇÃO PRÓXIMA`, `N° CERTIFICADO`, `ERRO MÁXIMO ENCONTRADO`, `RESPONSÁVEL POR VALIDAR`, `STATUS (DIAS)`) pertencem ao domínio de agendamentos e certificações (`003-agendamento-certificados`), não sendo duplicadas como fonte de verdade neste módulo.
- A importação em lote da planilha Excel existente (`AN-NR-MAN-1001`) fica fora do escopo obrigatório da v1 (podendo ser adicionada posteriormente como utilitário sobre os contratos de cadastro definidos aqui), mas os dados de semente inicial ou testes cobrirão exemplos reais das áreas e instrumentos da planilha.
- Instrumentadores (`INSTRUMENTADOR`) têm permissão para cadastrar e atualizar instrumentos da sua própria filial (pois no chão de fábrica são eles quem gerenciam tecnicamente as TAGs), ficando reservada exclusivamente a `ADMINISTRADOR` a gestão estrutural de Filiais, Departamentos, Empresas Terceirizadas, Parâmetros e a inativação de Instrumentos.
