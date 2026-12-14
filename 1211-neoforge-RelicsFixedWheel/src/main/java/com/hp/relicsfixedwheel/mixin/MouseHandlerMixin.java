package com.hp.relicsfixedwheel.mixin;

import com.hp.relicsfixedwheel.client.FixedWheelManager;
import net.minecraft.client.MouseHandler;
import net.minecraft.util.SmoothDouble;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 拦截 MouseHandler#turnPlayer：当固定技能圆盘打开时，将鼠标增量转为圆盘指针位移并彻底阻止角色视角转动。
 */
@Mixin(MouseHandler.class)
public class MouseHandlerMixin {
    @Shadow
    private double accumulatedDX;

    @Shadow
    private double accumulatedDY;

    @Shadow
    @Final
    private SmoothDouble smoothTurnX;

    @Shadow
    @Final
    private SmoothDouble smoothTurnY;

    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void rfw$lockCameraWhileWheelOpen(double movementTime, CallbackInfo ci) {
        if (!FixedWheelManager.isCameraLocked()) {
            return;
        }
        if (this.accumulatedDX != 0.0D || this.accumulatedDY != 0.0D) {
            FixedWheelManager.consumeMouseDelta(this.accumulatedDX, this.accumulatedDY);
            this.accumulatedDX = 0.0D;
            this.accumulatedDY = 0.0D;
        }
        this.smoothTurnX.reset();
        this.smoothTurnY.reset();
        ci.cancel();
    }
}
