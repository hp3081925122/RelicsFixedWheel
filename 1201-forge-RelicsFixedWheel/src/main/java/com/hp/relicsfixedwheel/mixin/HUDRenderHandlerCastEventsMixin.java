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
 * 接管 1.20.1 Relics HUDRenderHandler$CastEvents 的按键与持续施法 tick 逻辑。
 */
@Mixin(value = HUDRenderHandler.CastEvents.class, remap = false)
public class HUDRenderHandlerCastEventsMixin {
    @Inject(method = "onKeyPressed", at = @At("HEAD"), cancellable = true)
    private static void rfw$onKeyPressed(InputEvent.MouseButton.Pre event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        ci.cancel();
    }

    @Inject(method = "onPlayerTick", at = @At("HEAD"), cancellable = true)
    private static void rfw$onPlayerTick(TickEvent.PlayerTickEvent event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.onPlayerTickCastMaintain(event);
        ci.cancel();
    }
}
