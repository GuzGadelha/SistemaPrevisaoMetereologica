# Prática Offline 2 — Monitoramento Meteorológico e Alerta de Tempestades

**Disciplina:** Sistemas Distribuídos (2026.2) · **UFERSA**

**Autor:** Gustavo Gadelha<br>**Tecnologias:** Java 17 · Sockets TCP/UDP · RMI (Java RPC) · Threads · Coleções thread-safe

Sistema distribuído para monitoramento meteorológico e alerta precoce de
tempestades severas em uma cidade dividida em **Zona Norte** e **Zona Sul**,
cada uma com **5 sensores** atendidos por um **nó de Borda**, enviando dados a
um **Datacenter replicado** (3 réplicas de Compute + 3 nós de Storage) consumido
por um **Dashboard da Defesa Civil**.

---

## 1. Arquitetura

```
                         ┌─────────────────────────────────────────┐
                         │  Serviço Unificado (auth)               │
                         │  TCP 40000 (bootstrap) + UDP 40001 (NTP)│
                         └───────▲───────────────────────▲─────────┘
                                 │ (1) autenticação       │ (1) autenticação
                    ┌────────────┴────────┐      ┌────────┴────────────┐
                    │  Camada de Coleta   │      │   Dashboard (RMI)   │
                    │  5× Sensor_Norte_XX │      │  Defesa Civil       │
                    │  5× Sensor_Sul_XX   │      └────────▲────────────┘
                    └─────────┬───────────┘               │ RMI (consulta)
                        (2) UDP a cada 2s                  │
             ┌──────────────┴───────────────┐              │
             │  Borda-Norte   Borda-Sul     │              │
             │  UDP 41010      UDP 41011    │              │
             │  votação maioria + janela 10s│              │
             │  alertas + store-and-forward │              │
             └──────────────┬───────────────┘              │
                        (3) TCP (lotes → líder)            │
             ┌──────────────▼───────────────┐              │
             │  Compute: Server-1/2/3       │──────────────┘
             │  TCP 42001..3 + RMI 43001..3 │
             │  eleição (Raft) + 5 análises │
             └──────────────┬───────────────┘
                        (4) RMI (PersistBatch / ReplicateRecord)
             ┌──────────────▼───────────────┐
             │  Storage: Node-1/2/3         │
             │  RMI 45001..3 · quórum W=2   │
             └──────────────────────────────┘
```

**Fluxo ponta a ponta:** os sensores autenticam no Serviço Unificado (uma única
requisição devolve token + endereço da borda), sincronizam o relógio físico
(Cristian/NTP), e enviam leituras por **UDP** a cada 2 s. A borda aplica
**votação por maioria** (descartando leituras bizantinas), agrega **janelas de
10 s**, emite alertas locais e envia lotes por **TCP** ao líder do Compute
(retêm na fila local se o link cair, *store-and-forward*). O líder do Compute
persiste via **RMI** nos 3 nós de Storage (quórum W = 2 de 3), executa as
**5 análises globais** e atende o Dashboard. As 3 réplicas do Compute elegem um
líder por **heartbeat + eleição estilo Raft**.

### Tabela de portas (tudo em `127.0.0.1`)

| Componente | TCP | UDP | RMI registry |
|---|---|---|---|
| Serviço Unificado (auth) | 40000 | 40001 (tempo) | — |
| Borda-Norte / Borda-Sul | — | 41010 / 41011 | — |
| Server-1 / Server-2 / Server-3 | 42001 / 42002 / 42003 | — | 43001 / 43002 / 43003 |
| Storage-Node-1 / 2 / 3 | — | — | 45001 / 45002 / 45003 |

---

## 2. Como compilar e executar

**Requisito:** JDK 17+ (testado com OpenJDK 17).

```bat
:: Compilar
build.bat

:: Executar a demonstração completa (CT-01 a CT-05 + 2 consultas)
run.bat
:: ou, se já compilou:
java -cp out Main

:: Acelerar a simulação (divide os tempos por 5) para validação rápida
java "-Doff2.fator=5" -cp out Main
```

Cada componente também pode rodar como **processo independente:**

```bat
java -cp out Main auth                    :: Serviço Unificado + tempo
java -cp out Main storage 0               :: Storage-Node-1 (índices 0..2)
java -cp out Main compute 0               :: Server-1 (índices 0..2)
java -cp out Main edge Norte              :: Borda-Norte (Norte|Sul)
java -cp out Main sensor Sensor_Norte_01 Norte senha123
java -cp out Main dashboard               :: Dashboard da Defesa Civil
```

---

## 3. Casos de teste (CT-01 a CT-05)

O `sim.Simulador` executa os casos em sequência e registra em log o resultado
esperado. Cada caso está mapeado abaixo para o que deve ser observado:

| Caso | Estímulo injetado | Evidência no log |
|---|---|---|
| **CT-01** Bootstrap & Auth | 10 sensores iniciam; `Sensor_Sul_05` com credencial inválida | `rejeitando credencial inválida` + `CT-01 resultado: 9 autenticados, 1 rejeitado` |
| **CT-02** Ruído bizantino | `Sensor_Norte_03` passa a enviar 600 mm/h e 850 km/h | `leitura bizantina descartada (outlier físico): Sensor_Norte_03` + `CT-02 ... NENHUM alerta falso` |
| **CT-03** Replicação via RPC | 4 de 5 sensores Norte em tempestade (chuva > 60 mm/h) | `RPC PersistBatch -> Storage-Node-*` + `quórum de escrita atingido` + `lotes ... = [10, 10, 10]` |
| **CT-04** Store-and-forward + relógio | deriva de +10 s na Borda-Norte; link cortado por 15 s | `deriva injetada: +10000 ms` + `link INTERROMPIDO` + `fila pendente esvaziada` |
| **CT-05** Queda de líder | `Server-1` é derrubado | `PROCESSO DERRUBADO` + `ELEITO LÍDER` + `CT-05 ... novo líder = Server-2` |

Ao final, o Dashboard executa as **duas consultas analíticas** exigidas no
roteiro de avaliação (Risco de Alagamento e Auditoria de Saúde dos 10 sensores).

---

## 4. Documentação dos arquivos

### 4.1 `common/` — tipos e utilidades compartilhadas

| Arquivo | Responsabilidade |
|---|---|
| `Config.java` | Constantes centralizadas (hosts, portas, nomes, limiares, quórum, tempos) + `idsSensores()` + getters de tempo com fator de aceleração. |
| `Log.java` | Logging com carimbo de tempo e nome do componente (`info`, `erro`, `evento`). |
| `LamportClock.java` | Relógio lógico de Lamport (`tick()`, `receber(tm)`, `get()`). |
| `RelogioSincronizado.java` | Relógio físico com offset (`agora()`, `injetarDeriva()`, `aplicarOffset()`). |
| `Ntp.java` | Cliente NTP/Cristian: `calcularOffset(host, porta)`. |
| `ServidorTempo.java` | Servidor de tempo UDP (Runnable) que responde consultas `a;x;y`. |
| `LeituraMeteorologica.java` | Medição de um sensor (Serializable): sensorId, zona, timestampOrigem + 7 variáveis. |
| `LoteMeteorologico.java` | Lote consolidado da borda (Serializable): borda, janela, leituras aceitas/descartadas, alerta, timestampOrigem. |
| `TokenSessao.java` | Token de sessão emitido na autenticação. |
| `RequisicaoBootstrap.java` / `RespostaBootstrap.java` | Protocolo de bootstrap (credencial+tipo → token+destino). |
| `AnuncioLider.java` | Anúncio de liderança (nome, portas, termo) enviado ao Serviço Unificado. |
| `PedidoLider.java` | Requisição "quem é o líder?" (usada pelas Bordas). |

### 4.2 `auth/UnifiedAuthServer.java` — Serviço Unificado

- **Atributos:** `credenciais` (ConcurrentHashMap), `lider` (AnuncioLider), `rodando`, `porta`.
- **Métodos:** `registrar`, `registrarCredenciaisPadrao`, `getLider`, `run` (aceita conexões e cria `AtendimentoBootstrap` por cliente), `parar`, `main`.
- **Classe interna** `AtendimentoBootstrap`: trata `AnuncioLider`, `PedidoLider` e `RequisicaoBootstrap` (valida credencial e roteia sensor→borda / dashboard→líder).

### 4.3 `sensor/Sensor.java` — microcontrolador

- **Atributos:** `id`, `zona`, `senha`, `relogio`, `random`, flags `modoBizantino`/`modoTempestade`/`desconectado`, `portaBorda`, `token`.
- **Métodos:** `run` (bootstrap → sincroniza relógio → coleta), `bootstrap()`, `sincronizarRelogio()`, `coletar()`, `gerarLeitura()`, `serializar()`/`desserializar()`, controles `setModoBizantino`/`setModoTempestade`/`setDesconectado`.

### 4.4 `edge/` — Borda

- **`VotadorMaioria.java`** — votação por maioria. `votar(leituras)` devolve
  `Resultado` (aceitas, descartadas e médias); `ehFisicamenteAbsurdo(l)`
  distingue falha bizantina de minoria legítima.
- **`EdgeServer.java`** — borda (Runnable). Atributos: `nome`, `zona`, `udpPort`,
  `relogio`, `filaPendente` (LinkedBlockingQueue), `contadorAnomalias`
  (AtomicInteger), `linkOnline`, `liderTcpPort`. Métodos: `run`, `sincronizarRelogio`,
  `receberUdp`, `agregarJanelas`, `processarJanela`, `agruparPorSensor`,
  `avaliarAlerta`, `encaminhar`, `enviarLote`, `redescobrirLider`, `esvaziarFila`,
  `setLinkOnline`.

### 4.5 `compute/` — Camada de Computação

- **`ComputeService.java`** — interface RMI do Dashboard (`isLider`, `getStatusZonas`,
  `consultaRiscoAlagamento`, `consultaAuditoriaSaude`, `getAnalises`, `getEventos`, `getNome`).
- **`MensagemControle.java`** — mensagem de heartbeat/eleição (Serializable) com
  tipo, termo, remetente, líder e timestamp lógico.
- **`AnalisesGlobais.java`** — as 5 análises (`nowcasting`, `riscoAlagamento`,
  `frenteClimatica`, `historicoExtremos`, `auditoriaSaude`), todas puras.
- **`ComputeServer.java`** — réplica (Runnable + ComputeService). Estados
  SEGUIDOR/CANDIDATO/LÍDER; atributos de consenso (`termo`, `votedFor`,
  `liderIndex`, `ultimoHeartbeat`), dados (`lotes`, `anomaliasPorSensor`,
  `sensoresVistos`, `eventos`). Métodos: `tratarControle`, `tratarLote`,
  `persistirComQuorum` (W=2), `executarAnalises`, `replicarRegistro`,
  `iniciarEleicao`, `pedirVoto`, `enviarHeartbeats`, `anunciarLideranca`,
  `reconstruirEstado` (recupera dados do Storage após failover), `derrubar`.

### 4.6 `storage/` — Camada de Armazenamento

- **`StorageService.java`** — interface RMI (`persistBatch`, `replicateRecord`,
  `queryHistory`, `getQuantidadeLotes`, `getRegistros`, `listarLotes`).
- **`StorageServiceImpl.java`** — implementação com `lotes`
  (CopyOnWriteArrayList), `registros` (ConcurrentHashMap), `historico`.
- **`StorageNode.java`** — nó (Runnable) que exporta o serviço no registry RMI.

### 4.7 `dashboard/Dashboard.java` — cliente

- **Atributos:** `id`, `senha`, `rodando`, `rmiPortaLider`.
- **Métodos:** `bootstrap()`, `conectar()` (com failover em 3 níveis), `lookup`,
  `ehLider`, `descobrirLider`, `executarConsultas` (as 2 consultas finais).

### 4.8 `sim/Simulador.java` — orquestrador dos casos de teste

- **Atributos:** referências a auth, storageNodes, computeServers, bordas,
  dashboard, sensores.
- **Métodos:** `subirInfraestrutura`, `ct01`..`ct05`, `consultasFinais`,
  `contagensStorage` (lê os 3 nós via RMI).

### 4.9 `Main.java`, `build.bat`, `run.bat`

- `Main.java` despacha para o Simulador ou para o componente escolhido.
- `build.bat` compila tudo com `-encoding UTF-8`; `run.bat` compila e executa.

---

## 5. Observações de implementação

- **Processos vs. threads:** o `Simulador` inicia os componentes como threads na
  mesma JVM (padrão da prática offline 1), mas cada classe tem `main` próprio e
  toda comunicação usa sockets/RMI reais, permitindo a execução em processos
  independentes sem alterar o código.
- **Ordering (CT-04):** o líder ordena os lotes por `timestampOrigem`, que é um relógio
  sincronizado do sensor, e não pela hora de chegada (ver
  `ComputeServer.tratarLote`).
- **Continuidade após failover (CT-05):** o novo líder reconstrói seu estado a
  partir dos Storage Nodes (`reconstruirEstado`), garantindo que o Dashboard não
  perca o histórico.
- **Escala de tempo:** todos os tempos do enunciado (2 s, 10 s, heartbeat) são
  os reais; o sistema aceita `-Doff2.fator=N` para acelerar a demonstração.
