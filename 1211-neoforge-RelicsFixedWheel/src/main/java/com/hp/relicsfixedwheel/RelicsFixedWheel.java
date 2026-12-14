package com.hp.relicsfixedwheel;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Relics: Fixed Wheel 主入口类。
 * 独立客户端附属模组：在打开 Relics 主动技能轮盘时锁定角色视角，并将全部技能以固定圆盘方式围绕中心排布。
 */
@Mod(RelicsFixedWheel.MOD_ID)
public class RelicsFixedWheel {
    public static final String MOD_ID = "relics_fixed_wheel";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public RelicsFixedWheel(IEventBus modEventBus, ModContainer modContainer) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            modContainer.registerConfig(ModConfig.Type.CLIENT, RFWConfig.SPEC);
            LOGGER.info("Relics: Fixed Wheel client module initialized.");
        }
    }
}
