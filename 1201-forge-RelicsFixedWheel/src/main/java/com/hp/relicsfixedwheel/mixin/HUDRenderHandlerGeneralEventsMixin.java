package com.hp.relicsfixedwheel.mixin;

import com.hp.relicsfixedwheel.RFWConfig;
import com.hp.relicsfixedwheel.client.FixedWheelManager;
import it.hurts.sskirillss.relics.system.casts.handlers.HUDRenderHandler;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.TickEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 接管 1.20.1 Relics HUDRenderHandler$GeneralEvents 的滚轮切换与顶部栏动画更新。
 */
@Mixin(value = HUDRenderHandler.GeneralEvents.class, remap = false)
public class HUDRenderHandlerGeneralEventsMixin {
    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private static void rfw$onMouseScroll(InputEvent.MouseScrollingEvent event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.onMouseScroll(event);
        ci.cancel();
    }

    @Inject(method = "onPlayerTick", at = @At("HEAD"), cancellable = true)
    private static void rfw$onPlayerTick(TickEvent.PlayerTickEvent event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.onPlayerTickGeneral(event);
        ci.cancel();
    }
}
