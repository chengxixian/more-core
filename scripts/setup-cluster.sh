#!/usr/bin/env bash
set -euo pipefail

BASE_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$BASE_DIR"

echo "============================================================"
echo "   More Core (MC) — 分布式 NeoForge 集群一键配置工具 (Linux)"
echo "============================================================"
echo "[信息] 当前基准服务端目录: $BASE_DIR"
echo "  (提示: 本目录将作为 Master Proxy，其余 Worker 将生成在 workers/worker-1..N)"

if [[ ! -d "$BASE_DIR/mods" ]]; then
  echo "[警告] 未检测到 mods/ 目录，请确认脚本放在 NeoForge 服务端文件夹内（与 run.sh、mods 同级）！"
  read -r -p "是否仍要继续？[y/N]: " cont
  [[ "${cont,,}" == "y" ]] || exit 0
fi

CPU_COUNT="$(nproc 2>/dev/null || echo 1)"
MAX_CORE=$((CPU_COUNT - 1))
echo "[信息] 检测到本机逻辑 CPU 核心数: $CPU_COUNT (编号 0..$MAX_CORE)"

read -r -p "1) 请输入需要创建的 Worker 数量 (建议 2~4) [默认: 2]: " WORKER_SIZE
WORKER_SIZE="${WORKER_SIZE:-2}"

echo ""
echo "2) 调整每个 Worker（核心节点）负责的区块范围 (region_size，每环宽度 = 2^region_size 区块)："
echo "   - region_size = 2 : 每环  4 区块 (约  64 格步长) -> 适合近距离测试跨界迁移"
echo "   - region_size = 3 : 每环  8 区块 (约 128 格步长) -> 适合小型本地测试服"
echo "   - region_size = 4 : 每环 16 区块 (约 256 格步长) -> 适合中小规模生存服"
echo "   - region_size = 5 : 每环 32 区块 (约 512 格步长) -> [推荐默认值] 平衡负载且减少频繁跨界"
echo "   - region_size = 6 : 每环 64 区块 (约1024 格步长) -> 适合大地图分散探索服"
while true; do
  read -r -p "请输入 region_size (0..16) [默认: 5]: " REGION_SIZE
  REGION_SIZE="${REGION_SIZE:-5}"
  STEP_CHUNKS=$((1 << REGION_SIZE))
  STEP_BLOCKS=$((STEP_CHUNKS * 16))
  echo "[信息] 分片预览 (worker_size=$WORKER_SIZE, region_size=$REGION_SIZE, 步长=$STEP_CHUNKS 区块 / $STEP_BLOCKS 方块):"
  for ((w=1; w<=WORKER_SIZE; w++)); do
    OUTER_C=$((w * STEP_CHUNKS))
    OUTER_B=$((w * STEP_BLOCKS))
    if (( w == 1 && WORKER_SIZE == 1 )); then
      echo "  - Worker 1 : 负责全图全部区块"
    elif (( w == 1 )); then
      echo "  - Worker 1 (中心区) : 区块 [-$STEP_CHUNKS..$((STEP_CHUNKS-1))] x [-$STEP_CHUNKS..$((STEP_CHUNKS-1))] (约 -$STEP_BLOCKS..$((STEP_BLOCKS-1)) 格)"
    elif (( w < WORKER_SIZE )); then
      INNER_C=$(((w-1) * STEP_CHUNKS))
      echo "  - Worker $w (第 $w 环) : 外框区块 [-$OUTER_C..$((OUTER_C-1))] 减去内框 [-$INNER_C..$((INNER_C-1))] (外框 -$OUTER_B..$((OUTER_B-1)) 格)"
    else
      INNER_C=$(((w-1) * STEP_CHUNKS))
      INNER_B=$(((w-1) * STEP_BLOCKS))
      echo "  - Worker $w (最外环) : 区块 [-$INNER_C..$((INNER_C-1))] 之外所有区域 (|X|或|Z| >= $INNER_B 格)"
    fi
  done
  read -r -p "是否使用以上区块分片范围？[Y/n]: " ok_r
  ok_r="${ok_r:-y}"
  [[ "${ok_r,,}" == "y" ]] && break
done

read -r -p "3) 请输入 Proxy 对外游戏端口 [默认: 25565]: " PROXY_PORT
PROXY_PORT="${PROXY_PORT:-25565}"

read -r -p "4) 请输入 Worker 1 内部隧道起始端口 [默认: 25566]: " BASE_TUNNEL_PORT
BASE_TUNNEL_PORT="${BASE_TUNNEL_PORT:-25566}"

read -r -p "5) 请输入 Worker 1 内部 MC 端口 [默认: 25571]: " BASE_GAME_PORT
BASE_GAME_PORT="${BASE_GAME_PORT:-25571}"

echo ""
echo "6) 基础访问控制设置（统一在 Proxy 生效，Worker 自动关闭）："
read -r -p "   - 是否开启正版验证 (online-mode)? [Y/n]: " ON_M
ON_M="${ON_M:-y}"
PROXY_ONLINE="$([[ "${ON_M,,}" == "y" ]] && echo true || echo false)"

read -r -p "   - 是否开启白名单 (white-list)? (MC 26.3 默认开启，测试服建议 N) [y/N]: " WL_M
WL_M="${WL_M:-n}"
PROXY_WL="$([[ "${WL_M,,}" == "y" ]] && echo true || echo false)"
PROXY_ENFORCE_WL="false"
if [[ "$PROXY_WL" == "true" ]]; then
  read -r -p "   - 是否开启 enforce-whitelist (踢出未加白在线玩家)? [y/N]: " EWL_M
  EWL_M="${EWL_M:-n}"
  PROXY_ENFORCE_WL="$([[ "${EWL_M,,}" == "y" ]] && echo true || echo false)"
fi

COPY_WORLD="n"
if [[ -d "$BASE_DIR/world" ]]; then
  read -r -p "7) 检测到 world/ 存档，是否复制到各 Worker？[y/N]: " COPY_WORLD
  COPY_WORLD="${COPY_WORLD:-n}"
fi

echo ""
echo "8) 请选择进程绑定 CPU 核心 (taskset) 方式："
echo "   [1] 自动平均分配核心（推荐）"
echo "   [2] 手动为 Proxy 与每个 Worker 指定核心（如 0,1 或 2-5）"
echo "   [3] 不绑定核心"
read -r -p "请选择 [默认: 1]: " BIND_MODE
BIND_MODE="${BIND_MODE:-1}"

declare -A CORE_MAP
if [[ "$BIND_MODE" == "1" ]]; then
  NODE_COUNT=$((WORKER_SIZE + 1))
  if (( CPU_COUNT <= NODE_COUNT )); then
    CORE_MAP[0]="$((0 % CPU_COUNT))"
    for ((w=1; w<=WORKER_SIZE; w++)); do
      CORE_MAP[$w]="$((w % CPU_COUNT))"
    done
  else
    PROXY_CORES=$(( CPU_COUNT >= NODE_COUNT + 2 ? 2 : 1 ))
    if (( PROXY_CORES == 2 )); then
      CORE_MAP[0]="0,1"
    else
      CORE_MAP[0]="0"
    fi
    REM=$((CPU_COUNT - PROXY_CORES))
    BASE_PER=$((REM / WORKER_SIZE))
    EXTRA=$((REM % WORKER_SIZE))
    CUR=$PROXY_CORES
    for ((w=1; w<=WORKER_SIZE; w++)); do
      TAKE=$(( BASE_PER + (w <= EXTRA ? 1 : 0) ))
      END=$((CUR + TAKE - 1))
      if (( CUR == END )); then
        CORE_MAP[$w]="$CUR"
      else
        CORE_MAP[$w]="$CUR-$END"
      fi
      CUR=$((END + 1))
    done
  fi
elif [[ "$BIND_MODE" == "2" ]]; then
  read -r -p "请输入 Proxy 绑定核心 (如 0,1 或 0-1): " CORE_MAP[0]
  for ((w=1; w<=WORKER_SIZE; w++)); do
    read -r -p "请输入 Worker $w 绑定核心 (如 2-7): " CORE_MAP[$w]
  done
fi

LAUNCH_CMD="bash run.sh nogui"
if [[ -f "$BASE_DIR/run.sh" ]]; then
  LAUNCH_CMD="bash run.sh nogui"
elif [[ -f "$BASE_DIR/start.sh" ]]; then
  LAUNCH_CMD="bash start.sh"
fi

CONNECTIONS=""
for ((w=1; w<=WORKER_SIZE; w++)); do
  TPORT=$((BASE_TUNNEL_PORT + w - 1))
  [[ -n "$CONNECTIONS" ]] && CONNECTIONS+=", "
  CONNECTIONS+="\"127.0.0.1:${TPORT}:${w}\""
done

set_prop() {
  local file="$1" key="$2" val="$3"
  touch "$file"
  if grep -qE "^[[:space:]]*${key}=" "$file"; then
    sed -i.bak "s|^[[:space:]]*${key}=.*|${key}=${val}|" "$file"
    rm -f "${file}.bak"
  else
    echo "${key}=${val}" >> "$file"
  fi
}

write_toml() {
  local file="$1" is_proxy="$2" wid="$3" log_tick="$4" tport="$5"
  mkdir -p "$(dirname "$file")"
  cat > "$file" <<EOF
[Server]
is_proxy = $is_proxy
worker_id = $wid
log_tick_time = $log_tick

[Nodes]
worker_size = $WORKER_SIZE
region_size = $REGION_SIZE

["Auto start"]
use_arbiter = false
arbiter_addr = "http://localhost:8080"
this_port = $tport
connections = [$CONNECTIONS]

[Tests]
auto_tp = false
tp_range = 1920
EOF
}

[[ -f "$BASE_DIR/eula.txt" ]] || echo "eula=true" > "$BASE_DIR/eula.txt"
set_prop "$BASE_DIR/server.properties" "server-port" "$PROXY_PORT"
set_prop "$BASE_DIR/server.properties" "online-mode" "$PROXY_ONLINE"
set_prop "$BASE_DIR/server.properties" "white-list" "$PROXY_WL"
set_prop "$BASE_DIR/server.properties" "enforce-whitelist" "$PROXY_ENFORCE_WL"
write_toml "$BASE_DIR/config/dsl-server.toml" "true" "0" "false" "$PROXY_PORT"

TASKSET_PREFIX=""
if [[ -n "${CORE_MAP[0]:-}" ]]; then
  TASKSET_PREFIX="taskset -c ${CORE_MAP[0]} "
fi
cat > "$BASE_DIR/start-proxy.sh" <<EOF
#!/usr/bin/env bash
cd "\$(dirname "\$0")"
exec ${TASKSET_PREFIX}${LAUNCH_CMD}
EOF
chmod +x "$BASE_DIR/start-proxy.sh"

mkdir -p "$BASE_DIR/workers"
for ((w=1; w<=WORKER_SIZE; w++)); do
  WDIR="$BASE_DIR/workers/worker-$w"
  TPORT=$((BASE_TUNNEL_PORT + w - 1))
  GPORT=$((BASE_GAME_PORT + w - 1))
  mkdir -p "$WDIR"

  EXCLUDES=(--exclude=workers --exclude=logs --exclude=crash-reports --exclude=backups --exclude=.git --exclude='setup-cluster.*' --exclude='start-*.bat' --exclude='start-*.sh')
  [[ "${COPY_WORLD,,}" == "y" ]] || EXCLUDES+=(--exclude=world)
  if command -v rsync >/dev/null 2>&1; then
    rsync -a "${EXCLUDES[@]}" "$BASE_DIR/" "$WDIR/"
  else
    tar -C "$BASE_DIR" "${EXCLUDES[@]}" -cf - . | tar -C "$WDIR" -xf -
  fi

  set_prop "$WDIR/eula.txt" "eula" "true"
  set_prop "$WDIR/server.properties" "server-port" "$GPORT"
  set_prop "$WDIR/server.properties" "online-mode" "false"
  set_prop "$WDIR/server.properties" "white-list" "false"
  set_prop "$WDIR/server.properties" "enforce-whitelist" "false"
  write_toml "$WDIR/config/dsl-server.toml" "false" "$w" "true" "$TPORT"

  WTASK=""
  if [[ -n "${CORE_MAP[$w]:-}" ]]; then
    WTASK="taskset -c ${CORE_MAP[$w]} "
  fi
  cat > "$WDIR/start-worker-$w.sh" <<EOF
#!/usr/bin/env bash
cd "\$(dirname "\$0")"
exec ${WTASK}${LAUNCH_CMD}
EOF
  chmod +x "$WDIR/start-worker-$w.sh"
  echo "[完成] Worker $w -> workers/worker-$w (隧道=$TPORT, MC=$GPORT, 核心=${CORE_MAP[$w]:-默认})"
done

cat > "$BASE_DIR/start-all.sh" <<EOF
#!/usr/bin/env bash
cd "\$(dirname "\$0")"
for w in \$(seq 1 $WORKER_SIZE); do
  nohup bash "workers/worker-\$w/start-worker-\$w.sh" > "workers/worker-\$w/console.log" 2>&1 &
  echo "[信息] Worker \$w 已在后台启动 (PID=\$!)"
done
echo "请确认所有 Worker 的 console.log 出现 Done (...)! 后按回车启动 Proxy..."
read -r
exec bash "$BASE_DIR/start-proxy.sh"
EOF
chmod +x "$BASE_DIR/start-all.sh"

echo "[完成] Linux 集群配置完成！运行 ./start-all.sh 启动。"
