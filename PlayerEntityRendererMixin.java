package com.example.survivalfly.mixin;

import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityRenderer.class)
public abstract class PlayerEntityRendererMixin {

    @Inject(method = "setupTransforms(Lnet/minecraft/client/network/AbstractClientPlayerEntity;Lnet/minecraft/client/util/math/MatrixStack;FFFF)V", at = @At("TAIL"))
    private void survivalfly$applyFlightTilt(
            AbstractClientPlayerEntity player,
            MatrixStack matrices,
            float animationProgress,
            float bodyYaw,
            float tickDelta,
            float scale,
            CallbackInfo ci
    ) {
        if (!player.getAbilities().flying
                || player.isCreative()
                || player.isSpectator()
                || player.isFallFlying()
                || player.isSwimming()
                || player.hasVehicle()) {
            return;
        }

        // Smooth hovering bob up and down
        float hoverBob = MathHelper.sin(animationProgress * 0.14F) * 0.06F;
        matrices.translate(0.0F, hoverBob, 0.0F);

        // Tilt forward based on horizontal velocity (up to ~55 degrees when flying fast)
        double horizontalSpeed = player.getVelocity().horizontalLength();
        float speedFactor = (float) MathHelper.clamp(horizontalSpeed / 0.45, 0.0, 1.0);
        float pitchDegrees = MathHelper.lerp(speedFactor, 6.0F, 55.0F);

        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-pitchDegrees));
    }
}
