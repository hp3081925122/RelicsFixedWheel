package com.hp.relicsfixedwheel;

import com.hp.relicsfixedwheel.client.FixedWheelManager;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Relics: Fixed Wheel（1.20.1 Forge）主入口类。
 * 独立客户端附属模组：呼出 Relics 主动技能轮盘时锁定角色视角，并将全部技能按固定圆盘围绕中心稳定排布。
 */
@Mod(RelicsFixedWheel.MOD_ID)
public class RelicsFixedWheel {
    public static final String MOD_ID = "relics_fixed_wheel";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public RelicsFixedWheel() {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, RFWConfig.SPEC);
            MinecraftForge.EVENT_BUS.register(FixedWheelManager.Events.class);
            LOGGER.info("Relics: Fixed Wheel (1.20.1 Forge) client module initialized.");
        });
    }
}
