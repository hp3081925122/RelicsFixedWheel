package com.hp.relicsfixedwheel.mixin;

import com.hp.relicsfixedwheel.RFWConfig;
import com.hp.relicsfixedwheel.client.FixedWheelManager;
import it.hurts.sskirillss.relics.client.handlers.ActiveAbilitiesClientHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 接管 Relics 原生主动技能轮盘的渲染与输入事件，替换为固定圆盘交互。
 */
@Mixin(value = ActiveAbilitiesClientHandler.class, remap = false)
public class ActiveAbilitiesClientHandlerMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private static void rfw$onRender(GuiGraphics guiGraphics, float partialTick, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.render(guiGraphics, partialTick);
        ci.cancel();
    }

    @Inject(method = "onClientTick", at = @At("HEAD"), cancellable = true)
    private static void rfw$onClientTick(ClientTickEvent.Post event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            FixedWheelManager.forceReset();
            return;
        }
        FixedWheelManager.onClientTick();
        ci.cancel();
    }

    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private static void rfw$onMouseButton(InputEvent.MouseButton.Pre event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.onMouseButton(event);
        ci.cancel();
    }

    @Inject(method = "onMouseInput", at = @At("HEAD"), cancellable = true)
    private static void rfw$onMouseInput(InputEvent.InteractionKeyMappingTriggered event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.onMouseInput(event);
        ci.cancel();
    }

    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private static void rfw$onMouseScroll(InputEvent.MouseScrollingEvent event, CallbackInfo ci) {
        if (!RFWConfig.isEnabled()) {
            return;
        }
        FixedWheelManager.onMouseScroll(event);
        ci.cancel();
    }
}
