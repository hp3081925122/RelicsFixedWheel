package com.hp.relicsfixedwheel.mixin;

import it.hurts.sskirillss.relics.system.casts.handlers.HUDRenderHandler;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * 访问 1.20.1 Relics 原生 HUDRenderHandler 的卡片渲染与状态字段。
 */
@Mixin(value = HUDRenderHandler.class, remap = false)
public interface HUDRenderHandlerAccessor {
    @Accessor("selectedIndex")
    static int getSelectedIndex() {
        throw new AssertionError();
    }

    @Accessor("selectedIndex")
    static void setSelectedIndex(int index) {
        throw new AssertionError();
    }

    @Accessor("animationDelta")
    static void setAnimationDelta(int delta) {
        throw new AssertionError();
    }

    @Accessor("castShakeDelta")
    static void setCastShakeDelta(int delta) {
        throw new AssertionError();
    }

    @Invoker("drawAbility")
    static void invokeDrawAbility(GuiGraphics guiGraphics, LocalPlayer player, int relativeOffset, float x, float y, float partialTicks) {
        throw new AssertionError();
    }
}
