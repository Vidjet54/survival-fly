package com.example.survivalfly.mixin;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerEntityModel.class)
public abstract class PlayerEntityModelMixin<T extends LivingEntity> extends BipedEntityModel<T> {

    @Shadow @Final public ModelPart leftSleeve;
    @Shadow @Final public ModelPart rightSleeve;
    @Shadow @Final public ModelPart leftPants;
    @Shadow @Final public ModelPart rightPants;
    @Shadow @Final public ModelPart jacket;

    public PlayerEntityModelMixin(ModelPart root) {
        super(root);
    }

    @Inject(method = "setAngles(Lnet/minecraft/entity/LivingEntity;FFFFF)V", at = @At("TAIL"))
    private void survivalfly$animateSurvivalFlight(
            T livingEntity,
            float limbAngle,
            float limbDistance,
            float animationProgress,
            float headYaw,
            float headPitch,
            CallbackInfo ci
    ) {
        if (!(livingEntity instanceof PlayerEntity player)) {
            return;
        }
        if (!player.getAbilities().flying
                || player.isCreative()
                || player.isSpectator()
                || player.isFallFlying()
                || player.isSwimming()
                || player.hasVehicle()) {
            return;
        }

        double horizontalSpeed = player.getVelocity().horizontalLength();
        float speedFactor = (float) MathHelper.clamp(horizontalSpeed / 0.45, 0.0, 1.0);
        float sway = MathHelper.sin(animationProgress * 0.14F) * 0.08F;

        // Keep head looking forward when body tilts during fast flight
        this.head.pitch -= MathHelper.lerp(speedFactor, 0.05F, 0.65F);
        this.hat.copyTransform(this.head);

        // Arms: relaxed out when hovering, swept back dynamically at full speed
        float armPitch = MathHelper.lerp(speedFactor, 0.12F, 0.95F);
        float armRoll = MathHelper.lerp(speedFactor, 0.35F, 0.25F);
        this.leftArm.pitch = armPitch + sway;
        this.rightArm.pitch = armPitch - sway;
        this.leftArm.roll = -armRoll - Math.abs(sway) * 0.5F;
        this.rightArm.roll = armRoll + Math.abs(sway) * 0.5F;

        // Legs: gently floating with subtle alternating motion
        float legPitch = MathHelper.lerp(speedFactor, 0.10F, 0.35F);
        float legWave = MathHelper.sin(animationProgress * 0.18F) * 0.10F;
        this.leftLeg.pitch = legPitch + legWave;
        this.rightLeg.pitch = legPitch - legWave;
        this.leftLeg.roll = -0.06F;
        this.rightLeg.roll = 0.06F;

        // Keep outer skin layers synchronized with limbs and torso
        this.leftSleeve.copyTransform(this.leftArm);
        this.rightSleeve.copyTransform(this.rightArm);
        this.leftPants.copyTransform(this.leftLeg);
        this.rightPants.copyTransform(this.rightLeg);
        this.jacket.copyTransform(this.body);
    }
}
