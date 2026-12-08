package io.github.chengxixian.dsl;

import com.mojang.logging.LogUtils;
import io.github.chengxixian.dsl.core.config.DslConfig;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(DslMod.MOD_ID)
public class DslMod {
    public static final String MOD_ID = "dsl";
    public static final Logger LOGGER = LogUtils.getLogger();

    public DslMod() {
        DslConfig cfg = DslConfig.loadOrCreateDefault();
        LOGGER.info("Distributed Minecraft (DSL) 1.21.1 loaded: role={}, workerId={}, workers={}, regionSize={}",
                cfg.isProxy() ? "PROXY" : "WORKER",
                cfg.workerId(),
                cfg.workerSize(),
                cfg.regionSize());
    }
}
