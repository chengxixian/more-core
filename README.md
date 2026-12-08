# More Core (MC) — More Core mc neoforge mod

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[English](#english) | [中文](#中文)

---

## 中文

**More Core**（简称为 **MC**——没错，一个专门用来给 MC 分布式扩核的模组，简称居然也叫 **MC**，主打一个物理与字母双重意义上的“多核套娃”！）是一款 **More Core mc neoforge mod**。本项目基于 Manuel Barrachina Dasí 的学位论文《*Mejora en el rendimiento de aplicaciones mediante la distribución de la carga. Aplicación al juego "Minecraft"*》实现分布式 Minecraft 服务端，将论文中的 **Master Proxy + Router + Concentric Square-Ring Sharded Workers（主代理 + 路由器 + 同心方环分片节点）** 架构移植并实现于 **Minecraft NeoForge（同时支持 `1.21.1` 与 `26.3`）**。

### 核心架构与实现特性

| 论文机制 | 本项目实现组件 | 说明 |
| --- | --- | --- |
| **同心方环空间分区** | `DomainPartitioner` (`:core`) | 按区块（`regionSize` 个大区块 = 32×`regionSize` 方块半径步长）以螺旋环序号 `1..N` 将三维/二维主世界划分到各个 Worker，并过滤跨界区块读写、实体追踪（`ChunkTrackingViewMixin`）及区块刻计算（`ServerChunkCacheMixin`、`TickingTrackerMixin` / `SimulationChunkTrackerMixin`）。 |
| **无修改客户端网关（Master Proxy）** | `CustomDedicatedServer`、`RemotePlayerList`、`Router` | Proxy 完成标准握手、Login、Configuration（含 NeoForge 26.3 `PrepareSpawnTaskMixin`），将入站 Play 数据包转发至玩家当前所属 Worker（`ProxyServerGameListener` + `ConnectionMixin`），自身不Tick世界和实体（`MinecraftServerMixin`）。 |
| **5 阶段 Netty 多路复用隧道** | `DslProtocol`、`WorkerTunnel`、`ProxyListenerImpl`、`WorkerListenerImpl`、`ProxyPlayerConnection` | Proxy 与每个 Worker 间仅维持一条持久 TCP 隧道，在 `ProxyPlayerConnection` 上为每个真实玩家或 FakePlayer 虚拟出独立 `Connection` 与 `EmbeddedChannel`，动态绑定原生/NeoForge `GameProtocols` 编解码 `SbWrapperPacket` / `PbWrapperPacket`。 |
| **跨节点无缝视野加载（ChunkLoadingFakePlayer）** | `ChunkLoadingFakePlayer`、`PlayerChunkSenderMixin` | 玩家接近分片边界时，通过 `PbFakePlayer*Fanout` 在相邻 Worker 上生成隐身零开销的 `ChunkLoadingFakePlayer`，跳过 `ClientboundChunkBatchFinishedPacket` 等待限制直接流式发送邻域区块并抑制非视觉控制包。 |
| **无感知玩家与实体无缝迁移** | `BorderEventHandler`、`LocalPlayerList`、`RouterState` | 监听 NeoForge `EntityEvent.EnteringSection` 事件，在跨界瞬间序列化 NBT 状态迁移到目标 Worker，Proxy 在迁移期间通过 `RouterState` 按 FIFO 缓存并重放玩家入站数据包，源节点静默卸载并转回反向视野 `FakePlayer`，客户端零断线。 |
| **最大时间共识与全局聊天** | `TimeSyncCoordinator`、`Router`、`WorkerListenerImpl` | Proxy 周期性收集各 Worker 时间戳（`1.21.1` 使用 `gameTime/dayTime`，`26.3` 同步 `ServerClockManager` 的 `WorldClocks.OVERWORLD`），取最大时间广播同步并向所有节点转发全服系统聊天。 |
| **互不冲突的实体 ID 分段分配** | `EntityIdAllocator` + `EntityAccessor` | 将 32 位正整数区间平均切分给 `workerId = 1..workerSize`，避免不同 Worker 上生成的实体 ID 与原生玩家客户端冲突。 |
| **断线持久化重连** | `ProxyPlayerStore` | Proxy 在 `<playerDir>/<uuid>.dat` 持久化玩家最后所在 `workerId` 与坐标，断线重连后直接路由回上次持有其存档的 Worker。 |
| **Arbiter 动态端口发现** | `ArbiterClient` + `arbiter/arbiter.py` | 支持 Worker 启动向 Arbiter（`POST /register`）注册端口，Proxy 通过 `GET /workers` 自动拉取拓扑连接。 |
| **Tick 性能遥测** | `TickMetricsLogger` | 在 Worker 节点输出 `logs/dsl-metrics-worker-<id>.csv`，记录每个 Tick 的耗时（mspt）、TPS、堆内存、已加载区块数、真实玩家与 FakePlayer 数量。 |

### 模块结构与版本支持

| Gradle 模块 | Minecraft 版本 | NeoForge 版本 | Java 工具链 | 输出产物 |
| --- | --- | --- | --- | --- |
| `:core` | 跨版本共享 | — | Java 21 | 分区算法、配置、时间同步、路由状态、Arbiter 客户端、CSV 遥测及 JUnit 5 单元测试 |
| `:neoforge-1.21.1` | `1.21.1` (Protocol 767) | `21.1.180` | Java 21 | `neoforge-1.21.1/build/libs/dsl-mc1.21.1-1.0.0.jar` |
| `:neoforge-26.3` | `26.3` (Protocol 777) | `26.3.0.119` | Java 25 | `neoforge-26.3/build/libs/dsl-mc26.3-1.0.0.jar` |

> **Minecraft 26.3 注意事项**：MC `26.3` 的 `DedicatedServerProperties` 默认将 `white-list` 设为 `true`，测试或内网联机请在各节点 `server.properties` 中显式设置 `white-list=false`（或将玩家加入白名单）。

### 构建与测试

```bash
# 运行共享核心单元测试与全版本构建
./gradlew clean test build

# 分别构建单个版本
./gradlew :neoforge-1.21.1:build
./gradlew :neoforge-26.3:build
```

产物位于：
- `neoforge-1.21.1/build/libs/dsl-mc1.21.1-1.0.0.jar`
- `neoforge-26.3/build/libs/dsl-mc26.3-1.0.0.jar`

### 快速部署（示例：1 Proxy + 2 Workers）

1. 在 3 个服务器目录（`worker1`、`worker2`、`proxy`）中安装对应 MC 版本的 NeoForge 服务端，并将对应版本的 `dsl-mc<version>-1.0.0.jar` 放入各自 `mods/` 目录。
2. 在各目录生成或创建 `config/dsl-server.toml`：

```toml
# Proxy 节点配置示例 (proxy/config/dsl-server.toml)
[Server]
is_proxy = true
worker_id = 0
log_tick_time = false

[Nodes]
worker_size = 2
region_size = 2

["Auto start"]
use_arbiter = false
arbiter_addr = "http://localhost:8080"
this_port = 25565
connections = ["127.0.0.1:25566:1", "127.0.0.1:25567:2"]

[Tests]
auto_tp = false
tp_range = 1920
```

Worker 1 / Worker 2 只需将 `is_proxy = false`、`log_tick_time = true`、`worker_id` 分别设为 `1` 和 `2`、`this_port` 设为 `25566` 和 `25567`。
3. 如需自动服务发现，可先运行：
   ```bash
   python arbiter/arbiter.py --host 0.0.0.0 --port 8080 --base-port 25566
   ```
   并将各节点 `use_arbiter = true`。
4. 先启动所有 Worker，待出现 `Done (...)!` 后启动 Proxy；客户端直接连接 Proxy 地址（如 `127.0.0.1:25565`）即可。

### 压测脚本（`benchmarks/`）

```bash
cd benchmarks
npm install
DSL_HOST=127.0.0.1 DSL_PORT=25565 DSL_BOTS=10 DSL_DURATION_SEC=120 DSL_MC_VERSION=1.21.1 npm run bench
```

### 已验证结果摘要

- `:core:test`：全部 JUnit 5 单元测试通过（`DomainPartitionerTest`、`EntityIdAllocatorTest`、`TruncatedNormalTeleportTest`、`TimeSyncCoordinatorTest`、`RouterStateTest`、`DslConfigTest`）。
- **MC 1.21.1 三节点实机 E2E（1 Proxy + 2 Workers）**：已通过 Worker 1 登录、Worker 2 跨边界 FakePlayer 区块流式加载、Worker 1 → Worker 2 无断线迁移、全局聊天广播、断线重连直连 Worker 2 持久化以及双 Worker CSV 性能指标采集。
- **MC 26.3 三节点实机 E2E（1 Proxy + 2 Workers）**：同样全部通过上述 5 项端到端断言（含 MC 26.3 `PrepareSpawnTaskMixin`、`ServerboundAcceptTeleportationPacket` 6 字段、客户端 Tick 结束信号 `ServerboundClientTickEndPacket` 与 `ServerClockManager` 时间同步）及双 Worker CSV 指标验证。

### 许可证

本项目采用 GNU General Public License v3.0 (GPL-3.0) 许可证，详见 [LICENSE](LICENSE)。

---

## English

**More Core** (abbreviated **MC** — yes, a Minecraft mod whose initials are also **MC**, because why settle for one MC when you can run More Core for more MC?) is a **More Core mc neoforge mod** implementing the master-proxy and concentric square-ring worker-sharding architecture proposed in Manuel Barrachina Dasí's thesis (*"Mejora en el rendimiento de aplicaciones mediante la distribución de la carga. Aplicación al juego 'Minecraft'"*), supporting both **Minecraft `1.21.1`** and **Minecraft `26.3`**.

### Key Features

- **Master Proxy & Transparent Packet Routing**: Unmodified vanilla/NeoForge clients connect to the Master Proxy (`RemotePlayerList`, `ProxyServerGameListener`, `ConnectionMixin`), which proxies all Play packets over persistent Netty tunnels while bypassing local chunk/entity simulation (`MinecraftServerMixin`, `PrepareSpawnTaskMixin` on 26.3).
- **Concentric Square-Ring Sharding**: `DomainPartitioner` assigns spiral square rings (`regionSize` region radius step) across `workerId = 1..workerSize`, filtering out-of-domain chunk ticking, generation, and tracking (`ServerChunkCacheMixin`, `TickingTrackerMixin` / `SimulationChunkTrackerMixin`, `ChunkTrackingViewMixin`).
- **Cross-Border Chunk Streaming (`ChunkLoadingFakePlayer`)**: Spawns lightweight invisible fake players on neighboring Workers with `PlayerChunkSenderMixin` to stream visible adjacent chunks seamlessly across shard borders.
- **Seamless Player & Entity Migration**: Uses NeoForge `EntityEvent.EnteringSection` (`BorderEventHandler`) with FIFO in-flight buffering (`RouterState`) so players and non-player entities cross shard borders without disconnecting.
- **Max-Time Consensus, Global Chat, Disjoint Entity IDs & Reconnect Routing**: Synchronizes world time across Workers (including MC 26.3 `ServerClockManager`), broadcasts global chat, partitions `ENTITY_COUNTER` ID ranges via `EntityIdAllocator`, and persists last-visited Worker locations in `ProxyPlayerStore`.
- **Arbiter Discovery & CSV Metrics**: Includes standalone `arbiter/arbiter.py`, per-tick CSV metrics (`TickMetricsLogger`), and a Node.js load-test script in `benchmarks/`.

### Supported Versions & Artifacts

| Gradle Module | Minecraft | NeoForge | Java | Artifact |
| --- | --- | --- | --- | --- |
| `:core` | Shared | — | Java 21 | Pure-Java sharding/routing/sync/telemetry core + JUnit 5 tests |
| `:neoforge-1.21.1` | `1.21.1` (Protocol 767) | `21.1.180` | Java 21 | `neoforge-1.21.1/build/libs/dsl-mc1.21.1-1.0.0.jar` |
| `:neoforge-26.3` | `26.3` (Protocol 777) | `26.3.0.119` | Java 25 | `neoforge-26.3/build/libs/dsl-mc26.3-1.0.0.jar` |

> **Note for Minecraft 26.3**: Dedicated servers in MC `26.3` default `white-list=true`; set `white-list=false` in `server.properties` (or whitelist your players) when testing locally.

### Build

```bash
./gradlew clean test build
```

### License

GNU General Public License v3.0 (GPL-3.0) — see [LICENSE](LICENSE).
