package com.hp.relicsfixedwheel.mixin;

import com.hp.relicsfixedwheel.RFWConfig;
import com.hp.relicsfixedwheel.client.FixedWheelManager;
import it.hurts.sskirillss.relics.system.casts.handlers.HUDRenderHandler;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 接管 1.20.1 Relics 原生 HUDRenderHandler#render，在启用时替换为固定圆盘绘制。
 */
@Mixin(value = HUDRenderHandler.class, remap = false)
public class HUDRenderHandlerMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private static void rfw$onRender(GuiGraphics guiGraphics, float partialTicks, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.render(guiGraphics, partialTicks);
        ci.cancel();
    }
}
