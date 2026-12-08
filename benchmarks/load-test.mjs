import mineflayer from 'mineflayer';

const HOST = process.env.DSL_HOST || '127.0.0.1';
const PORT = Number(process.env.DSL_PORT || 25565);
const BOTS = Number(process.env.DSL_BOTS || 10);
const DURATION_SEC = Number(process.env.DSL_DURATION_SEC || 120);
const STAGGER_MS = Number(process.env.DSL_STAGGER_MS || 500);
const VERSION = process.env.DSL_MC_VERSION || '1.21.1';

const activeBots = [];

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function spawnBot(index) {
  const username = `DslBench_${index}`;
  const bot = mineflayer.createBot({
    host: HOST,
    port: PORT,
    username,
    version: VERSION,
    auth: 'offline',
  });

  let walkTimer = null;

  bot.once('spawn', () => {
    console.log(`[Bench] ${username} spawned at (${bot.entity.position.x.toFixed(1)}, ${bot.entity.position.z.toFixed(1)})`);
    walkTimer = setInterval(() => {
      const yaw = Math.random() * Math.PI * 2;
      bot.look(yaw, 0, true).catch(() => {});
      bot.setControlState('forward', true);
      bot.setControlState('sprint', true);
      if (Math.random() < 0.2) {
        bot.setControlState('jump', true);
        setTimeout(() => bot.setControlState('jump', false), 150);
      }
    }, 1500);
  });

  bot.on('kicked', (reason) => {
    console.warn(`[Bench] ${username} kicked:`, reason);
  });

  bot.on('error', (err) => {
    console.warn(`[Bench] ${username} error:`, err.message);
  });

  bot.on('end', () => {
    if (walkTimer) {
      clearInterval(walkTimer);
    }
  });

  return bot;
}

async function main() {
  console.log(`[Bench] Connecting ${BOTS} bots to ${HOST}:${PORT} (MC ${VERSION}) for ${DURATION_SEC}s...`);
  for (let i = 1; i <= BOTS; i++) {
    activeBots.push(spawnBot(i));
    await sleep(STAGGER_MS);
  }

  await sleep(DURATION_SEC * 1000);
  console.log('[Bench] Stopping bots...');
  for (const bot of activeBots) {
    try {
      bot.quit('Benchmark completed');
    } catch {
    }
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
