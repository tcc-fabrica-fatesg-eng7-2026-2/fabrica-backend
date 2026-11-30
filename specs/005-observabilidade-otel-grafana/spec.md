# Feature Specification: Observabilidade Distribuída (Traces, Métricas e Logs Críticos) com OpenTelemetry e Grafana

**Feature Branch**: `005-observabilidade-otel-grafana`

**Created**: 2026-11-30

**Status**: Draft

**Input**: User description: "Agora vamos pensar em observabilidade para o projeto de backend. Seguindo a metodologia SDD crie o plano de um projeto para tracers, metricas e logs (inicialmente somente logs de erros e criticos) usando OpenTelemetry e Grafana. Lembre-se de criar composes separados para ambientes de desenvolvimento e produção."

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Rastreamento Distribuído Ponta a Ponta nos 4 Microserviços (Priority: P1)

Operadores e engenheiros precisam acompanhar o caminho completo de uma operação de negócio através dos quatro microserviços (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`), desde a requisição HTTP inicial, passando pelos eventos assíncronos da Saga e CQRS até a chamada externa à empresa terceirizada (Metrika), identificando em qual serviço ou salto ocorreu lentidão ou falha.

**Why this priority**: Em uma arquitetura orientada a eventos com quatro serviços e banco por serviço, sem rastreamento distribuído correlacionado é inviável diagnosticar onde uma calibração travou ou falhou entre agendamento, mensageria e integração externa.

**Independent Test**: Pode ser testada disparando uma requisição HTTP que atravessa mensageria assíncrona (por exemplo, criação de instrumento ou disparo de agendamento) e verificando a geração de um único `traceId` correlacionando o span HTTP de origem, o span do produtor de mensagem, o span do consumidor no serviço destino e o span de chamada externa/banco, visível no visualizador de traces.

**Acceptance Scenarios**:

1. **Given** os quatro microserviços em execução conectados ao coletor de telemetria, **When** uma requisição HTTP é atendida por qualquer serviço, **Then** um trace é emitido contendo `service.name`, rota normalizada, código HTTP, duração e estado (`OK` ou `ERROR`).
2. **Given** um fluxo assíncrono em que `equipment-service` ou `scheduling-service` publica uma mensagem e outro serviço a consome, **When** a mensagem é processada no serviço consumidor, **Then** o contexto de rastreamento (`traceId`/`parentSpanId`) é propagado automaticamente via cabeçalhos da mensagem, encadeando produtor e consumidor na mesma árvore de trace.
3. **Given** uma chamada do `integration-service` ao sistema da empresa terceirizada que falha ou sofre retentativa, **When** a operação é executada, **Then** o span registra o erro sem expor credenciais/tokens e fica imediatamente localizável no painel de traces.

---

### User Story 2 - Coleta de Métricas Operacionais e de Domínio (Priority: P1)

Engenheiros de software e gestores técnicos precisam visualizar em tempo quase real a saúde operacional dos quatro microserviços — taxa de requisições, taxa de erros HTTP `4xx`/`5xx`, latência (p50/p95/p99), uso de memória/CPU/threads da JVM, pool de conexões de banco — bem como indicadores de negócio da automação de calibrações (agendamentos enviados, falhas de integração, ciclos de polling e certificados coletados).

**Why this priority**: Métricas agregadas permitem detectar degradação sistêmica, saturação de recursos e aumento anormal de falhas na terceirizada antes que impactem os prazos metrológicos da planta.

**Independent Test**: Pode ser testada executando chamadas aos endpoints dos serviços e acionando um ciclo de agendamento/sincronização, confirmando que as séries temporais operacionais e customizadas de domínio são coletadas pelo coletor, armazenadas na base de métricas e renderizadas nos painéis pré-provisionados.

**Acceptance Scenarios**:

1. **Given** um microserviço em operação recebendo tráfego REST, **When** requisições são processadas, **Then** métricas padronizadas de duração, contagem por rota/status e recursos de runtime ficam disponíveis e são ingeridas periodicamente na base de métricas.
2. **Given** operações críticas de domínio (`CalibrationBookingService`, `CertificatePollingService`, `VencimentoMonitorService`, `CertificadoService`), **When** ocorrem aberturas de calibração, falhas de envio, coleta de certificados ou validações técnicas, **Then** contadores de negócio rotulados por serviço e resultado são incrementados e exibidos nos painéis.

---

### User Story 3 - Coleta Seletiva de Logs Somente de Erros e Críticos com Correlação e Sanitização (Priority: P1)

Para evitar explosão de volume de armazenamento na v1, o pipeline centralizado de logs deve ingerir **exclusivamente** registros de severidade `ERROR` e `CRITICAL`/`FATAL`, descartando `DEBUG`, `INFO` e `WARN` no envio centralizado — mantendo o limiar configurável por variável de ambiente para expansão futura —, sempre anexando `traceId`, `spanId`, `service.name` e `deployment.environment`, e removendo qualquer senha, hash ou token antes da persistência.

**Why this priority**: Atende diretamente à restrição operacional definida pelo time (reduzir ruído e custo na fase inicial focando em incidentes reais) sem abrir mão da correlação trace ↔ log nem da conformidade de segurança da Constitution (Princípio V).

**Independent Test**: Pode ser testada emitindo logs de níveis `DEBUG`, `INFO`, `WARN` e `ERROR` (incluindo um erro simulando presença de `Authorization: Bearer ...` ou senha) e verificando que apenas os registros `ERROR`/`CRITICAL` chegam ao repositório centralizado de logs, contendo `traceId`/`spanId` válidos e segredos mascarados.

**Acceptance Scenarios**:

1. **Given** um microserviço executando fluxos normais que registram eventos `INFO` e `WARN`, **When** a telemetria é enviada ao pipeline centralizado, **Then** nenhum registro abaixo de `ERROR` é armazenado no backend central de logs (mantendo saída padrão local para depuração em console quando necessário).
2. **Given** uma exceção não tratada, falha definitiva de integração com a terceirizada ou erro crítico de persistência/mensageria (`ERROR` ou `CRITICAL`/`FATAL`), **When** o evento é registrado durante uma requisição ou consumo de mensagem, **Then** o log estruturado chega ao backend centralizado contendo `service.name`, `severity`, `trace_id`, `span_id`, mensagem e stack trace resumido, permitindo saltar diretamente do log para o trace correspondente.
3. **Given** uma mensagem de erro ou atributo que contenha token Bearer, senha ou segredo configurado, **When** passa pelo pipeline de telemetria, **Then** o valor sensível é mascarado antes de ser armazenado.

---

### User Story 4 - Orquestração Separada para Desenvolvimento e Produção com Painéis Prontos (Priority: P1)

A equipe precisa subir a stack de observabilidade de forma reproduzível e independente para **desenvolvimento local** (amostragem 100%, portas de diagnóstico expostas em `localhost`, retenção curta, acesso rápido para depuração) e para **produção** (rede interna isolada, credenciais obrigatórias via variáveis de ambiente, limites de CPU/memória, proteção de memória no coletor, amostragem inteligente mantendo 100% dos erros/latências altas e retenção estendida), já com fontes de dados correlacionadas e painéis provisionados automaticamente.

**Why this priority**: Configurações de desenvolvimento (100% de traces, portas abertas, sem limites de recursos) são inseguras e inviáveis em produção, enquanto restrições de produção dificultam o diagnóstico rápido durante o desenvolvimento e demonstrações acadêmicas.

**Independent Test**: Pode ser testada validando sintaticamente ambos os arquivos de composição (`dev` e `prod`), subindo a stack `dev` e confirmando o carregamento automático das fontes de dados correlacionadas e dos painéis no Grafana, e verificando que a composição `prod` falha imediatamente se variáveis sensíveis obrigatórias não forem informadas e impõe rede isolada e limites de recursos.

**Acceptance Scenarios**:

1. **Given** um desenvolvedor executando o ambiente local com o compose de desenvolvimento, **When** inicializa a stack de observabilidade, **Then** coletor, armazenamento de traces, métricas, logs e Grafana sobem saudáveis com datasources correlacionados (Metric ↔ Trace ↔ Log) e dashboards pré-carregados, aceitando telemetria dos 4 microserviços rodando tanto no host quanto em containers.
2. **Given** um operador preparando o deploy com o compose de produção, **When** tenta iniciar sem fornecer credenciais obrigatórias (como senha do administrador do Grafana), **Then** a inicialização é recusada antes de subir o serviço; quando configuradas, os backends internos permanecem inacessíveis fora da rede interna, com limites de recursos, política de reinício e amostragem de produção ativos.

---

### Edge Cases

- **Coletor indisponível ou lento**: O que acontece se o coletor OpenTelemetry estiver fora do ar quando um microserviço processar requisições de negócio? Os 4 microserviços MUST operar normalmente em modo não bloqueante (*fail-open*), sem falhar requisições HTTP, agendamentos ou consumo Kafka por indisponibilidade de observabilidade.
- **Execução de testes automatizados (`mvn test`)**: O que acontece durante a suíte de testes JUnit/H2/EmbeddedKafka? A exportação de telemetria para rede externa MUST permanecer desabilitada por padrão nos perfis de teste (`application.yml` de `src/test`), mantendo o tempo de build rápido e determinístico.
- **Filtro duplo de logs (`ERROR`/`CRITICAL`)**: E se algum serviço ou biblioteca emitir logs `INFO`/`WARN` mesmo após configuração local? O coletor central MUST aplicar uma segunda barreira de filtragem descartando severidades abaixo de `ERROR` antes de encaminhar ao armazenamento de logs.
- **Sanitização de segredos em dois níveis**: E se uma exceção incluir cabeçalho `Authorization: Bearer ...` ou credenciais do Metrika/JWT? Tanto a aplicação quanto o coletor MUST mascarar/remover campos sensíveis antes da persistência.
- **Amostragem em produção vs. erros críticos**: Se a taxa de amostragem em produção reduzir o volume de traces saudáveis (ex.: 10%), erros `5xx` ou falhas de integração podem ser perdidos? NÃO — a política de produção MUST preservar **100% dos traces com erro ou latência acima do limiar configurado**.
- **Conflito de portas com serviços existentes**: A stack de observabilidade MUST não colidir com as portas já ocupadas (`5432` Postgres, `8000` Metrika mock, `8081`–`8084` microserviços, `9092` Kafka).

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Todos os quatro microserviços (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) MUST emitir traces distribuídos via padrão OpenTelemetry (OTLP), identificando univocamente `service.name`, `service.version` e `deployment.environment`.
- **FR-002**: A propagação de contexto de rastreamento (W3C Trace Context) MUST funcionar automaticamente em chamadas HTTP de entrada/saída (incluindo chamadas do `integration-service` ao Metrika) e em mensagens assíncronas Kafka (produtores e consumidores).
- **FR-003**: Todos os quatro microserviços MUST expor e exportar métricas operacionais (HTTP RED, JVM, conexões JDBC e clientes Kafka) via OTLP para o coletor central.
- **FR-004**: Os serviços críticos de negócio (`scheduling-service` e `integration-service`) MUST registrar métricas customizadas de domínio (agendamentos gerados, comandos enviados, falhas de integração/DLQ, ciclos de polling, certificados coletados e validações técnicas concluídas).
- **FR-005**: Todos os quatro microserviços MUST emitir logs estruturados enriquecidos com `trace_id`, `span_id`, `service.name` e `severity`, configurados inicialmente com limiar de exportação centralizada restrito a `ERROR` e `CRITICAL`/`FATAL` (ajustável por variável de ambiente sem alteração de código).
- **FR-006**: O pipeline do coletor central MUST aplicar filtragem explícita de logs descartando qualquer registro com severidade inferior a `ERROR` antes de encaminhar ao backend de logs (defesa em profundidade).
- **FR-007**: Tanto a instrumentação dos serviços quanto o coletor central MUST sanitizar dados sensíveis (`Authorization`, `password`, `token`, `secret`, `jwt`) em logs e atributos de telemetria, garantindo conformidade com o Princípio V da Constitution.
- **FR-008**: A arquitetura de observabilidade MUST incluir um coletor central OpenTelemetry roteando traces para backend de traces (Grafana Tempo), métricas para backend de séries temporais (Prometheus) e logs para backend de logs (Grafana Loki).
- **FR-009**: O Grafana MUST ser provisionado automaticamente como código (IaC) com as três fontes de dados pré-configuradas e interligadas (Trace-to-Logs, Trace-to-Metrics, Logs-to-Traces e Exemplars) e dashboards iniciais cobrindo visão geral dos 4 microserviços, fluxo Kafka/Saga e erros críticos/integração Metrika.
- **FR-010**: A solução MUST fornecer composições Docker **separadas** para desenvolvimento (`docker-compose.observability.dev.yml`) e produção (`docker-compose.observability.prod.yml`), além de arquivos de configuração específicos por ambiente para o coletor e backends.
- **FR-011**: O ambiente de desenvolvimento MUST aplicar amostragem de 100% dos traces, retenção curta (ex.: 24h–72h), portas de diagnóstico expostas localmente e compatibilidade com microserviços executando no host ou em containers.
- **FR-012**: O ambiente de produção MUST aplicar isolamento de rede para backends internos, credenciais obrigatórias via variáveis de ambiente (sem senhas hardcoded), limites explícitos de CPU/memória, `memory_limiter` + `batch` no coletor, amostragem inteligente (*tail-based sampling*: 100% erros/latências altas + amostragem controlada de tráfego saudável), política de reinício, healthchecks e retenção estendida (ex.: 15d–30d).
- **FR-013**: A indisponibilidade ou lentidão do coletor de telemetria MUST NOT causar falha ou bloqueio nas operações de negócio dos quatro microserviços (*fail-open*).
- **FR-014**: Os perfis de teste automatizado (`src/test/resources/application.yml`) MUST manter a exportação externa de telemetria desabilitada por padrão e incluir testes automatizados verificando a instrumentação de tracing, métricas customizadas, filtro de severidade `ERROR` e ausência de regressão nos 33 testes existentes.
- **FR-015**: Toda a documentação de operação, variáveis de ambiente (`.env.observability.prod.example`) e registros empíricos no TCC (incluindo ADR-005) MUST ser entregue de forma versionada.

### Key Entities / Telemetry Artifacts

- **Resource Attributes (OpenTelemetry)**: Conjunto canônico anexado a todo sinal (`service.name`, `service.namespace = fabrica-backend`, `service.version`, `deployment.environment`).
- **Trace / Span**: Representação de uma operação HTTP, Kafka, JDBC ou cliente REST externo com `traceId`, `spanId`, `parentSpanId`, duração, status e atributos semânticos sanitizados.
- **Metric Series**: Séries temporais padrão (`http.server.requests`, `jvm.*`, `hikaricp.*`, `spring.kafka.*`) e de domínio (`fabrica.calibration.bookings.total`, `fabrica.calibration.polling.cycles.total`, `fabrica.calibration.certificates.collected.total`, `fabrica.calibration.certificates.validated.total`).
- **Critical Log Record**: Registro de log com `severity >= ERROR`, timestamp UTC, `service.name`, `trace_id`, `span_id`, `logger`, `message` sanitizada e `exception`.
- **Environment Stack Profile (`dev` vs `prod`)**: Conjunto isolado de Compose + configuração de Collector/Tempo/Loki/Prometheus/Grafana parametrizado para cada ambiente.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% dos 4 microserviços (`iam-service`, `equipment-service`, `scheduling-service`, `integration-service`) emitem traces, métricas e logs `ERROR`/`CRITICAL` correlacionados por `traceId`/`spanId` sob o mesmo padrão OpenTelemetry.
- **SC-002**: 100% dos fluxos assíncronos Kafka (CQRS e Saga de calibração) propagam o `traceId` de ponta a ponta entre produtor e consumidor sem quebra de árvore de trace.
- **SC-003**: 0% dos logs de nível `DEBUG`, `INFO` ou `WARN` são persistidos no backend centralizado de logs sob a configuração inicial, enquanto 100% dos logs `ERROR`/`CRITICAL` são entregues com correlação `traceId` e 0% de vazamento de senhas ou tokens.
- **SC-004**: Ambas as composições (`dev` e `prod`) passam na validação estrita (`docker compose -f ... config -q`), e a composição `prod` rejeita inicialização sem credenciais obrigatórias e declara limites de recursos e rede interna isolada em 100% dos serviços.
- **SC-005**: 100% da suíte completa do monorepo (`mvn test -B`, incluindo novos testes de observabilidade e os 33 testes funcionais existentes) passa sem falhas e sem exigir coletor externo ativo durante os testes.
- **SC-006**: O Grafana sobe com 3 datasources provisionados e correlacionados (Prometheus, Tempo, Loki) e dashboards prontos sem configuração manual após `docker compose up`.

## Assumptions

- Os 4 microserviços permanecem em Java 21 + Spring Boot `3.2.0` (ADR-003); a instrumentação utilizará bibliotecas nativas do ecossistema Spring Boot 3.2 / Micrometer Observation + OpenTelemetry OTLP (sem exigir mudança de arquitetura de runtime, mantendo compatibilidade caso o time deseje adicionar Java Agent futuramente).
- O `docker-compose.yml` existente (PostgreSQL 16 + Kafka KRaft) permanece preservado e interoperável com os novos arquivos dedicados `docker-compose.observability.dev.yml` e `docker-compose.observability.prod.yml` (que também podem ser combinados via `-f` ou executados de forma independente na mesma rede Docker).
- A política inicial de logs (`ERROR` e `CRITICAL`/`FATAL`) será controlada por variável de ambiente (`OTEL_LOG_LEVEL_THRESHOLD=ERROR`), permitindo habilitar `WARN` ou `INFO` futuramente sem recompilação.
- O alerta ativo via canais externos (PagerDuty/Slack/e-mail) permanece fora do escopo da v1 de observabilidade, ficando o Grafana pronto para regras de alerta futuras sobre as métricas e logs críticos coletados.
