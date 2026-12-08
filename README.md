# More Core (MC) — More Core mc neoforge mod

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)

[English](#english) | [中文](#中文)

---

## 中文

**More Core**（简称为 **MC**——没错，一个专门用来给 MC 分布式扩核的模组，简称居然也叫 **MC**，主打一个物理与字母双重意义上的“多核套娃”！）是一款 **More Core mc neoforge mod**。本项目基于 Manuel Barrachina Dasí 的学位论文《*Mejora en el rendimiento de aplicaciones mediante la distribución de la carga. Aplicación al juego "Minecraft"*》实现分布式 Minecraft 服务端，将论文中的 **Master Proxy + Router + Concentric Square-Ring Sharded Workers（主代理 + 路由器 + 同心方环分片节点）** 架构移植并实现于 **Minecraft NeoForge（同时支持 `1.21.1` 与 `26.3`）**。

> **客户端无需安装本模组**：玩家使用原版客户端或常规 NeoForge 客户端直连 **Master Proxy** 地址即可游玩，跨节点视野预加载与跨区迁移对玩家完全透明。

---

### 目录

1. [下载与版本要求](#下载与版本要求)
2. [一键集群配置脚本（推荐）](#一键集群配置脚本推荐)
3. [架构与核心特性](#架构与核心特性)
4. [手动部署指南（1 Proxy + 2 Workers）](#快速部署指南1-proxy--2-workers)
5. [配置文件详解（`config/dsl-server.toml`）](#配置文件详解configdsl-servertoml)
6. [基础运维：白名单、黑名单、OP 权限与正版验证](#基础运维白名单黑名单op-权限与正版验证)
7. [使用 Arbiter 自动服务发现](#使用-arbiter-自动服务发现)
8. [性能遥测与压测脚本（`benchmarks/`）](#性能遥测与压测脚本benchmarks)
9. [常见问题排查（FAQ）](#常见问题排查faq)
10. [从源码构建与测试](#从源码构建与测试)
11. [许可证](#许可证)

---

### 下载与版本要求

可直接从 [GitHub Releases](https://github.com/chengxixian/more-core/releases/tag/v1.0.0) 下载预编译 JAR：

| Gradle 模块 | Minecraft 版本 | NeoForge 版本 | Java 版本 | Release 产物 |
| --- | --- | --- | --- | --- |
| `:core` | 跨版本共享 | — | Java 21 | 分区算法、配置、时间同步、路由状态、Arbiter 客户端、CSV 遥测及单元测试 |
| `:neoforge-1.21.1` | `1.21.1` (Protocol 767) | `21.1.180` | Java 21 | `dsl-mc1.21.1-1.0.0.jar` |
| `:neoforge-26.3` | `26.3` (Protocol 777) | `26.3.0.119` | Java 25 | `dsl-mc26.3-1.0.0.jar` |

---

### 一键集群配置脚本（推荐）

仓库在 [`scripts/`](scripts/) 下提供了单文件自包含的一键配置脚本，无需手动复制文件和计算端口/核心掩码：

- **Windows**：[`scripts/setup-cluster.bat`](scripts/setup-cluster.bat)（单文件，双击即可运行）
- **Linux / macOS**：[`scripts/setup-cluster.sh`](scripts/setup-cluster.sh)（使用 `taskset -c` 绑定核心）

#### 放置位置与目录结构说明（以 `MoreCoreServer/` 文件夹为例）

假设你已经安装好了一个完整的 NeoForge 服务端，文件夹名字叫 **`MoreCoreServer/`**（即包含 `run.bat` / `run.sh`、`libraries/`、`mods/`、`server.properties` 的那个**服务端主文件夹**）。请把脚本**直接放进 `MoreCoreServer/` 文件夹内**（与 `run.bat`、`mods/` 同级，**不要**放进 `mods/` 或 `config/` 里面）：

```text
MoreCoreServer/                      <-- 你的原 NeoForge 服务端主文件夹（运行后自动成为 Master Proxy）
├── setup-cluster.bat                <-- 【把脚本放在这里！】（Linux 放 setup-cluster.sh）
├── run.bat                          <-- NeoForge 原生启动脚本
├── server.properties                <-- Proxy 对外配置（游戏端口、white-list、online-mode）
├── whitelist.json / banned-*.json   <-- Proxy 统一维护的白名单与黑名单文件
├── mods/
│   └── dsl-mc26.3-1.0.0.jar         <-- 放入对应 MC 版本的 More Core 模组（及其他服务端 Mod）
├── libraries/
├── config/
│   └── dsl-server.toml              <-- 脚本自动生成的 Proxy 配置（is_proxy = true）
├── start-proxy.bat                  <-- 脚本生成的 Proxy 绑核启动脚本
├── start-all.bat                    <-- 脚本生成的一键全集群启动脚本（双击启动）
└── workers/                         <-- 脚本自动创建的 Worker 总文件夹
    ├── worker-1/                    <-- 自动复制原服务端所有文件、libraries/、mods/ 与配置
    │   ├── config/dsl-server.toml   <-- 自动写入 worker_id = 1, this_port = 25566
    │   ├── server.properties        <-- 自动设为 online-mode=false, white-list=false
    │   └── start-worker-1.bat       <-- 自动生成的 Worker 1 绑核启动脚本
    └── worker-2/                    <-- 其余 Worker 依次类推（worker-2 .. worker-N）
```

#### 使用步骤（以 Windows 为例）

1. 将对应版本的 `dsl-mc<version>-1.0.0.jar` 放入 `MoreCoreServer/mods/`，并将 [`setup-cluster.bat`](scripts/setup-cluster.bat) 放入 **`MoreCoreServer/`** 文件夹中，**直接双击运行**。
2. 按命令行提示配置参数（直接回车可使用默认推荐值）：
   - **Worker 数量**（如 `2`、`4` 等）。
   - **调整每个 Worker（核心节点）负责的区块范围（`region_size`）**：命令行会列出常用 `region_size` 建议值（`2`=4区块/64格 调试用、`4`=16区块/256格 小中型服、`5`=32区块/512格 **推荐默认**、`6`=64区块/1024格 大地图）并**实时预览每个 Worker 负责的精确区块与方块坐标范围**，确认满意后再继续。
   - **Proxy 对外端口**（默认 `25565`）、**Worker 内部隧道起始端口**（默认 `25566` 起递增）及内部占位端口。
   - **基础访问控制开关**：交互式询问 Proxy 是否开启 **`online-mode`（正版验证）**、**`white-list`（白名单，含 MC 26.3 默认开启提示）** 及 **`enforce-whitelist`**（所有 Worker 会自动设为 `false` 以避免内部隧道被拦截）。
   - 若 `MoreCoreServer/` 下已有 `world/`，可选择是否复制存档到各个 Worker（或按相同种子各自生成）。
   - **进程绑定 CPU 核心（CPU Affinity）**：
     - `[1]` **自动平均分配**：自动读取本机逻辑核心数，为 Proxy 与每个 Worker 分配互不重叠的独占核心，并计算 Windows `/affinity 0x...` 掩码（Linux 为 `taskset -c`）。
     - `[2]` **手动指定核心**：可为 Proxy 与每个 Worker 分别指定核心编号（支持 `0,1` 或 `2-7` 区间格式）。
     - `[3]` **不绑定核心**：交由操作系统默认调度。
3. 运行结束后，直接双击 `MoreCoreServer/start-all.bat` 即可按“先启动全部 `workers/worker-*` → 等待就绪 → 再启动 Proxy”的顺序一键启动整套集群。

---

### 架构与核心特性

| 论文机制 | 本项目实现组件 | 说明 |
| --- | --- | --- |
| **同心方环空间分区** | `DomainPartitioner` (`:core`) | 按区块（`2^region_size` 区块步长）以螺旋环序号 `1..worker_size` 将主世界划分到各个 Worker，并过滤跨界区块读写、实体追踪（`ChunkTrackingViewMixin`）及区块刻计算（`ServerChunkCacheMixin`、`TickingTrackerMixin` / `SimulationChunkTrackerMixin`）。 |
| **无修改客户端网关（Master Proxy）** | `CustomDedicatedServer`、`RemotePlayerList`、`Router` | Proxy 完成标准握手、Login、Configuration（含 MC `26.3` `PrepareSpawnTaskMixin`），将入站 Play 数据包转发至玩家当前所属 Worker（`ProxyServerGameListener` + `ConnectionMixin`），自身不 Tick 世界和实体（`MinecraftServerMixin`）。 |
| **5 阶段 Netty 多路复用隧道** | `DslProtocol`、`WorkerTunnel`、`ProxyListenerImpl`、`WorkerListenerImpl`、`ProxyPlayerConnection` | Proxy 与每个 Worker 间仅维持一条持久 TCP 隧道，在 `ProxyPlayerConnection` 上为每个真实玩家或 FakePlayer 虚拟出独立 `Connection` 与 `EmbeddedChannel`，动态绑定原生/NeoForge `GameProtocols` 编解码 `SbWrapperPacket` / `PbWrapperPacket`。 |
| **跨节点无缝视野加载（ChunkLoadingFakePlayer）** | `ChunkLoadingFakePlayer`、`PlayerChunkSenderMixin` | 玩家接近分片边界时，通过 `PbFakePlayer*Fanout` 在相邻 Worker 上生成隐身零开销的 `ChunkLoadingFakePlayer`，跳过 `ClientboundChunkBatchFinishedPacket` 等待限制直接流式发送邻域区块并抑制非视觉控制包。 |
| **无感知玩家与实体无缝迁移** | `BorderEventHandler`、`LocalPlayerList`、`RouterState` | 监听 NeoForge `EntityEvent.EnteringSection` 事件，在跨界瞬间序列化 NBT 状态迁移到目标 Worker，Proxy 在迁移期间通过 `RouterState` 按 FIFO 缓存并重放玩家入站数据包，源节点静默卸载并转回反向视野 `FakePlayer`，客户端零断线。 |
| **最大时间共识与全局聊天** | `TimeSyncCoordinator`、`Router`、`WorkerListenerImpl` | Proxy 周期性收集各 Worker 时间戳（`1.21.1` 使用 `gameTime/dayTime`，`26.3` 同步 `ServerClockManager` 的 `WorldClocks.OVERWORLD`），取最大时间广播同步并向所有节点转发全服系统聊天。 |
| **互不冲突的实体 ID 分段分配** | `EntityIdAllocator` + `EntityAccessor` | 将 32 位正整数区间平均切分给 `workerId = 1..workerSize`，避免不同 Worker 上生成的实体 ID 与原生玩家客户端冲突。 |
| **断线持久化重连** | `ProxyPlayerStore` | Proxy 在 `<playerDir>/<uuid>.dat` 持久化玩家最后所在 `workerId` 与坐标，断线重连后直接路由回上次持有其存档的 Worker。 |
| **Arbiter 动态端口发现** | `ArbiterClient` + `arbiter/arbiter.py` | 支持 Worker 启动向 Arbiter（`POST /register`）注册端口，Proxy 通过 `GET /workers` 自动拉取拓扑连接。 |
| **Tick 性能遥测** | `TickMetricsLogger` | 在 Worker 节点输出 `logs/dsl-metrics-worker-<id>.csv`，记录每个 Tick 的耗时（mspt）、TPS、堆内存、已加载区块数、真实玩家与 FakePlayer 数量。 |

---

### 快速部署指南（1 Proxy + 2 Workers）

1. **准备服务端目录**：
   创建 3 个独立的 NeoForge 服务端目录：`worker1/`、`worker2/`、`proxy/`，分别安装对应 MC 版本的 NeoForge 服务端，并将对应版本的 `dsl-mc<version>-1.0.0.jar` 放入 3 个目录各自的 `mods/` 文件夹中。
2. **统一世界与基础 `server.properties`**：
   - 确保 `worker1/`、`worker2/`、`proxy/` 中的 `eula.txt` 均为 `eula=true`。
   - **重要**：所有节点的 `level-seed`（地图种子）、`level-type`、`difficulty` 必须保持完全一致，否则跨节点移动会出现地形断层。
   - **端口分配示例**：
     - `proxy/server.properties`：`server-port=25565`（玩家连接的端口）
     - `worker1/server.properties`：`server-port=25571`、`online-mode=false`、`white-list=false`
     - `worker2/server.properties`：`server-port=25572`、`online-mode=false`、`white-list=false`
     > 注：Worker 的内部 Netty 隧道端口由 `dsl-server.toml` 中的 `this_port` 指定（如 `25566`、`25567`），请勿与 `server-port` 冲突。
3. **编写 `config/dsl-server.toml`**：
   - `proxy/config/dsl-server.toml`：
     ```toml
     [Server]
     is_proxy = true
     worker_id = 0
     log_tick_time = false

     [Nodes]
     worker_size = 2
     region_size = 5

     ["Auto start"]
     use_arbiter = false
     arbiter_addr = "http://localhost:8080"
     this_port = 25565
     connections = ["127.0.0.1:25566:1", "127.0.0.1:25567:2"]

     [Tests]
     auto_tp = false
     tp_range = 1920
     ```
   - `worker1/config/dsl-server.toml`：仅将 `[Server]` 改为 `is_proxy = false`、`worker_id = 1`、`log_tick_time = true`，并将 `this_port = 25566`。
   - `worker2/config/dsl-server.toml`：仅将 `[Server]` 改为 `is_proxy = false`、`worker_id = 2`、`log_tick_time = true`，并将 `this_port = 25567`。
4. **按顺序启动节点**：
   1. 先启动 `worker1` 与 `worker2`，等待两个窗口均输出 `Done (...)!`。
   2. 再启动 `proxy`，看到日志提示已连接到 Worker 1 和 Worker 2 后即可接受玩家连接。
   3. 玩家在 Minecraft 客户端多人游戏界面添加 `127.0.0.1:25565`（或 Proxy 公网地址）进入游戏。

---

### 配置文件详解（`config/dsl-server.toml`）

首次启动会自动生成 `config/dsl-server.toml`，也支持通过 JVM `-D` 参数临时覆盖（无需改文件）：

| 配置段 / 键名 | 默认值 | JVM 覆盖参数 | 说明 |
| --- | --- | --- | --- |
| `Server.is_proxy` | `true` | `-Ddsl.is_proxy` | `true` 表示主代理（全局只能有 1 个）；`false` 表示分片 Worker。 |
| `Server.worker_id` | `0` | `-Ddsl.worker_id` | Proxy 固定为 `0`；Worker 必须为 `1` 到 `worker_size` 之间的整数。 |
| `Server.log_tick_time` | `false` | `-Ddsl.log_tick_time` | `true` 时在 `logs/dsl-metrics-worker-<id>.csv` 记录每个 Tick 性能数据（推荐 Worker 开启、Proxy 关闭）。 |
| `Nodes.worker_size` | `2` | `-Ddsl.worker_size` | 集群中 Worker 总数（`>= 1`），**所有节点必须完全一致**。 |
| `Nodes.region_size` | `5` | `-Ddsl.region_size` | 同心方环步长指数（`0..16`），每环宽度为 `2^region_size` 个区块。例如 `2` 代表 4 区块（64 格），`5` 代表 32 区块（512 格）。**所有节点必须完全一致**。 |
| `"Auto start".use_arbiter` | `false` | `-Ddsl.use_arbiter` | 是否启用 Python Arbiter 自动服务发现。 |
| `"Auto start".arbiter_addr` | `"http://localhost:8080"` | `-Ddsl.arbiter_addr` | Arbiter HTTP 服务地址（`use_arbiter = false` 时忽略）。 |
| `"Auto start".this_port` | `25565` | `-Ddsl.this_port` | 当前节点用于内部 Netty 隧道监听的端口（Worker 必须各不相同且不能与 `server-port` 冲突）。 |
| `"Auto start".connections` | `["127.0.0.1:25566:1", "127.0.0.1:25567:2"]` | `-Ddsl.connections` | `use_arbiter = false` 时 Proxy 连接所有 Worker 的端点列表，格式 `ip:port:worker_id`（JVM 参数可用英文逗号分隔）。 |
| `Tests.auto_tp` | `false` | `-Ddsl.auto_tp` | 测试选项：`true` 时新玩家登录会被随机传送到以 `(0, 0)` 为中心的截断正态分布坐标。 |
| `Tests.tp_range` | `1920` | `-Ddsl.tp_range` | `auto_tp = true` 时的随机传送边长范围（方块，必须 `>= 16`）。 |
| *(路径覆盖)* | `config/dsl-server.toml` | `-Ddsl.config` | 指定自定义配置文件路径。 |

---

### 基础运维：白名单、黑名单、OP 权限与正版验证

由于 **Master Proxy** 直接面对玩家客户端并接管握手、登录与断开流程，而 **Worker** 仅通过内部 Netty 隧道接收来自 Proxy 的玩家会话，因此各类基础开关的生效位置如下：

| 管理项 | 在哪个节点配置 / 执行 | 详细操作说明 |
| --- | --- | --- |
| **白名单（Whitelist）** | **Proxy 节点** | **开启白名单**：在 `proxy/server.properties` 设置 `white-list=true`（若希望把已在在线列表但未加白的玩家踢出，再设 `enforce-whitelist=true`），或在 Proxy 控制台执行 `/whitelist on`。<br>**关闭白名单**：在 `proxy/server.properties` 设置 `white-list=false`，或在 Proxy 控制台执行 `/whitelist off`。<br>**增删改查白名单**：在 Proxy 控制台执行 `/whitelist add <玩家名>`、`/whitelist remove <玩家名>`、`/whitelist list`、`/whitelist reload`（或编辑 `proxy/whitelist.json` 后执行 `/whitelist reload`）。<br>**Worker 侧**：所有 Worker 的 `server.properties` 应保持 `white-list=false`。 |
| **黑名单 / 封禁（Ban / Ban-IP）** | **Proxy 节点** | **封禁玩家**：在 Proxy 控制台执行 `/ban <玩家名> [原因]`，解封执行 `/pardon <玩家名>`，查看执行 `/banlist players`（对应 `proxy/banned-players.json`）。<br>**封禁 IP**：在 Proxy 控制台执行 `/ban-ip <IP或玩家名> [原因]`，解封执行 `/pardon-ip <IP>`，查看执行 `/banlist ips`（对应 `proxy/banned-ips.json`）。<br>*注：被封禁玩家在尝试连接 Proxy 时会被直接拒绝。* |
| **正版验证（`online-mode`）** | **Proxy 开启/关闭；Worker 固定关闭** | **正版服**：在 `proxy/server.properties` 设 `online-mode=true`。<br>**离线 / 内网测试服**：在 `proxy/server.properties` 设 `online-mode=false`。<br>**所有 Worker**：无论 Proxy 是否开启正版验证，所有 Worker 的 `server.properties` 都应设为 `online-mode=false`，并确保防火墙只放行 Proxy 的 `server-port`，禁止公网直连 Worker 端口。 |
| **OP 管理员权限** | **所有 Worker 节点保持同步** | 玩家在游戏内输入的 `/gamemode`、`/tp`、`/give` 等指令会被路由到当前所在的 Worker 执行。因此建议在**所有 Worker 节点**保持同一份 `ops.json`（或在各 Worker 控制台执行 `/op <玩家名>` / `/deop <玩家名>`）。 |
| **安全关服（`/stop`）** | **Proxy + 所有 Worker** | 建议先在 **Proxy** 控制台执行 `/stop` 断开玩家并保存最后路由位置，再在各个 **Worker** 控制台执行 `/stop` 保存各自区块与玩家存档。 |

> **Minecraft `26.3` 特别提醒**：MC `26.3` 原版服务端首次生成的 `server.properties` 默认将 **`white-list=true`**！如果未加白名单就直接连接，客户端会被提示未列入白名单。本地调试或公开服部署时，请务必在 Proxy（以及所有 Worker）的 `server.properties` 中显式设置 `white-list=false`，或在 Proxy 端提前添加白名单。

---

### 使用 Arbiter 自动服务发现

如果不希望在 `connections` 中手写所有 Worker 地址，可以使用仓库自带的 `arbiter/arbiter.py`：

1. 启动 Arbiter 服务：
   ```bash
   python arbiter/arbiter.py --host 0.0.0.0 --port 8080 --base-port 25566
   ```
2. 在 Proxy 与所有 Worker 的 `config/dsl-server.toml` 中设置：
   ```toml
   ["Auto start"]
   use_arbiter = true
   arbiter_addr = "http://localhost:8080"
   ```
3. 启动 Worker 时会自动向 `POST /register` 注册端口，Proxy 启动后会通过 `GET /workers` 自动发现并连接全部 Worker。

---

### 性能遥测与压测脚本（`benchmarks/`）

- **CSV 遥测**：当 Worker 开启 `log_tick_time = true` 时，会在对应 Worker 的 `logs/dsl-metrics-worker-<id>.csv` 中按 Tick 输出耗时（mspt）、TPS、内存占用、已加载区块数、真实玩家与 FakePlayer 数量。
- **Mineflayer 压测**：
  ```bash
  cd benchmarks
  npm install
  DSL_HOST=127.0.0.1 DSL_PORT=25565 DSL_BOTS=10 DSL_DURATION_SEC=120 DSL_MC_VERSION=1.21.1 npm run bench
  ```

---

### 常见问题排查（FAQ）

- **Q：玩家连接 Proxy 提示 `You are not white-listed on this server!`？**
  - 检查 `proxy/server.properties` 中的 `white-list` 是否误开（尤其是 **MC 26.3 默认 `white-list=true`**），或玩家名是否已通过 Proxy 控制台 `/whitelist add <玩家名>` 加入。
- **Q：玩家一直卡在连接中或日志提示找不到 Worker？**
  - 确认已**先启动所有 Worker 并等待 `Done (...)!`**，再启动 Proxy。
  - 检查 Proxy 的 `connections` 中的 `ip:port:worker_id` 是否与每个 Worker 的 `this_port`、`worker_id` 一一对应，且未被本地防火墙拦截。
- **Q：玩家跨越边界时被踢出或无法触发迁移？**
  - 检查所有节点的 `Nodes.worker_size` 和 `Nodes.region_size` 是否**完全一致**。
  - 检查每个 Worker 的 `server.properties` 是否都已将 `online-mode=false`、`white-list=false`。
- **Q：跨节点走路时地面高度/生物群系突然断层？**
  - 所有 Worker 的 `server.properties` 必须使用相同的 `level-seed` 与世界生成配置，且不要让不同 Worker 共用同一个 `world/` 目录锁文件。
- **Q：游戏内聊天、指令与世界时间怎么同步？**
  - 聊天由 Proxy 拦截后向全服节点广播；世界时间由 Proxy 周期性取各 Worker 最大值并同步（MC `26.3` 同步 `ServerClockManager`）。

---

### 从源码构建与测试

```bash
# 运行共享核心单元测试与全版本构建
./gradlew clean test build

# 分别构建单个版本
./gradlew :neoforge-1.21.1:build
./gradlew :neoforge-26.3:build
```

已验证状态：
- `:core:test`：11 项 JUnit 5 单元测试全部通过（`DomainPartitionerTest`、`EntityIdAllocatorTest`、`TruncatedNormalTeleportTest`、`TimeSyncCoordinatorTest`、`RouterStateTest`、`DslConfigTest`）。
- **MC 1.21.1 三节点实机 E2E（1 Proxy + 2 Workers）**：通过 Worker 1 登录、Worker 2 跨边界 FakePlayer 区块流式加载、Worker 1 → Worker 2 无断线迁移、全局聊天广播、断线重连直连 Worker 2 持久化以及双 Worker CSV 指标采集。
- **MC 26.3 三节点实机 E2E（1 Proxy + 2 Workers）**：同样全部通过上述 5 项端到端断言（含 MC 26.3 `PrepareSpawnTaskMixin`、`ServerboundAcceptTeleportationPacket` 6 字段、客户端 Tick 结束信号 `ServerboundClientTickEndPacket` 与 `ServerClockManager` 时间同步）及双 Worker CSV 指标验证。

### 许可证

本项目采用 **GNU General Public License v3.0 (GPL-3.0)** 许可证，详见 [LICENSE](LICENSE)。

---

## English

**More Core** (abbreviated **MC** — yes, a Minecraft mod whose initials are also **MC**, because why settle for one MC when you can run More Core for more MC?) is a **More Core mc neoforge mod** implementing the master-proxy and concentric square-ring worker-sharding architecture proposed in Manuel Barrachina Dasí's thesis (*"Mejora en el rendimiento de aplicaciones mediante la distribución de la carga. Aplicación al juego 'Minecraft'"*), supporting both **Minecraft `1.21.1`** and **Minecraft `26.3`**.

> **Vanilla / Standard Clients Supported**: Players do not need to install this mod on their client — they connect directly to the **Master Proxy** address.

### Key Features

- **Master Proxy & Transparent Packet Routing**: Unmodified vanilla/NeoForge clients connect to the Master Proxy (`RemotePlayerList`, `ProxyServerGameListener`, `ConnectionMixin`), which proxies all Play packets over persistent Netty tunnels while bypassing local chunk/entity simulation (`MinecraftServerMixin`, `PrepareSpawnTaskMixin` on 26.3).
- **Concentric Square-Ring Sharding**: `DomainPartitioner` assigns spiral square rings (`2^region_size` chunk radius step) across `worker_id = 1..worker_size`, filtering out-of-domain chunk ticking, generation, and tracking (`ServerChunkCacheMixin`, `TickingTrackerMixin` / `SimulationChunkTrackerMixin`, `ChunkTrackingViewMixin`).
- **Cross-Border Chunk Streaming (`ChunkLoadingFakePlayer`)**: Spawns lightweight invisible fake players on neighboring Workers with `PlayerChunkSenderMixin` to stream visible adjacent chunks seamlessly across shard borders.
- **Seamless Player & Entity Migration**: Uses NeoForge `EntityEvent.EnteringSection` (`BorderEventHandler`) with FIFO in-flight buffering (`RouterState`) so players and non-player entities cross shard borders without disconnecting.
- **Max-Time Consensus, Global Chat, Disjoint Entity IDs & Reconnect Routing**: Synchronizes world time across Workers (including MC 26.3 `ServerClockManager`), broadcasts global chat, partitions `ENTITY_COUNTER` ID ranges via `EntityIdAllocator`, and persists last-visited Worker locations in `ProxyPlayerStore`.
- **Arbiter Discovery & CSV Metrics**: Includes standalone `arbiter/arbiter.py`, per-tick CSV metrics (`TickMetricsLogger`), and a Node.js load-test script in `benchmarks/`.

### Supported Versions & Downloads

Pre-built JARs are available on [GitHub Releases](https://github.com/chengxixian/more-core/releases/tag/v1.0.0):

| Gradle Module | Minecraft | NeoForge | Java | Artifact |
| --- | --- | --- | --- | --- |
| `:core` | Shared | — | Java 21 | Pure-Java sharding/routing/sync/telemetry core + JUnit 5 tests |
| `:neoforge-1.21.1` | `1.21.1` (Protocol 767) | `21.1.180` | Java 21 | `dsl-mc1.21.1-1.0.0.jar` |
| `:neoforge-26.3` | `26.3` (Protocol 777) | `26.3.0.119` | Java 25 | `dsl-mc26.3-1.0.0.jar` |

### Quick Administration Notes (Whitelist, Bans, Auth, OPs)

- **One-Click Cluster Setup**: Copy [`scripts/setup-cluster.bat`](scripts/setup-cluster.bat) (Windows, double-click) or [`scripts/setup-cluster.sh`](scripts/setup-cluster.sh) (Linux, uses `taskset -c`) directly into an existing NeoForge server folder that already has `dsl-mc*.jar` in `mods/`. Run it to automatically configure the current folder as the Master Proxy, clone all server files and mods into `workers/worker-1..N`, generate `dsl-server.toml` / `server.properties`, optionally pin CPU cores (`/affinity` / `taskset`), and produce `start-all.bat` / `start-all.sh`.

- **Whitelist (`white-list`)**: Managed on the **Proxy** (`proxy/server.properties` -> `white-list=true|false`, or `/whitelist on|off|add|remove|reload` in the Proxy console). Keep `white-list=false` on all Workers.
  > **Important for Minecraft `26.3`**: Vanilla dedicated servers in MC `26.3` default to `white-list=true`. Explicitly set `white-list=false` in `server.properties` (or whitelist your players on the Proxy) when testing or running open servers.
- **Bans / IP Bans**: Run `/ban`, `/pardon`, `/ban-ip`, `/pardon-ip`, and `/banlist` on the **Proxy** console (backed by `proxy/banned-players.json` and `proxy/banned-ips.json`).
- **Online Mode (`online-mode`)**: Configure `online-mode=true` (or `false` for offline/local testing) on the **Proxy**, and keep `online-mode=false` on every **Worker** (do not expose Worker ports directly to the public internet).
- **OP Permissions & World Seed**: Keep `ops.json` and `level-seed` identical across all Workers. Start Workers first (wait for `Done (...)!`), then start the Proxy.

### Build

```bash
./gradlew clean test build
```

### License

GNU General Public License v3.0 (GPL-3.0) — see [LICENSE](LICENSE).
