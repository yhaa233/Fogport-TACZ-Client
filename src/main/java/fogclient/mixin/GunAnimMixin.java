package fogclient.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import fogclient.TaczState;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class GunAnimMixin {
    /** Suppress vanilla downward sword-swing animation when firing Fogport guns. */
    @Inject(method = "applyItemArmAttackTransform", at = @At("HEAD"), cancellable = true)
    private void fogclient$noSwordSwing(PoseStack pose, HumanoidArm arm, float swingProgress, CallbackInfo ci) {
        if (TaczState.active && TaczState.holdingGun) {
            ci.cancel();
        }
    }

    /** Apply TACZ-style 3D firing blowback, bolt-action cycle, sprint pose, reload tilt, and V-key inspect. */
    @Inject(method = "applyItemArmTransform", at = @At("TAIL"))
    private void fogclient$taczGunAnim(PoseStack pose, HumanoidArm arm, float equipProgress, CallbackInfo ci) {
        if (!TaczState.active || !TaczState.holdingGun) return;

        // 1. Tactical Sprint Pose (only when hipfiring, never while ADS)
        if (!TaczState.aiming && TaczState.sprintBlend > 0.005f) {
            float s = TaczState.sprintBlend;
            pose.translate(-0.14f * s, -0.06f * s, 0.04f * s);
            pose.rotateDegrees(Axis.YP, 36.0f * s);
            pose.rotateDegrees(Axis.XP, -14.0f * s);
            pose.rotateDegrees(Axis.ZP, 18.0f * s);
        }

        // Firing recoil is pure camera/view shake (in TaczState.stepFrame) — keep gun model steady in ADS!

        // 2. Bolt-Action Sniper Cycle Animation (only when hipfiring so scope stays steady)
        if (TaczState.boltCycling && !TaczState.aiming) {
            float b = (float) Math.sin(Math.min(1.0f, TaczState.boltProgress) * Math.PI);
            pose.translate(-0.04f * b, -0.03f * b, 0.07f * b);
            pose.rotateDegrees(Axis.ZP, 22.0f * b);
            pose.rotateDegrees(Axis.XP, 10.0f * b);
        }

        // 4. Smooth 3D reload magazine-tilt animation
        if (TaczState.reloading) {
            float p = TaczState.reloadProgress;
            float env = (float) Math.sin(Math.min(1.0f, p) * Math.PI);
            pose.translate(-0.08f * env, -0.14f * env, 0.04f * env);
            pose.rotateDegrees(Axis.ZP, 28.0f * env);
            pose.rotateDegrees(Axis.XP, -22.0f * env);
        }

        // 5. 3D Weapon Inspect animation (V key)
        if (TaczState.inspecting) {
            float t = TaczState.inspectProgress;
            float env = t < 0.15f ? t / 0.15f : t > 0.85f ? (1.0f - t) / 0.15f : 1.0f;
            float sweep = (float) Math.sin(t * Math.PI * 2.0f);
            pose.translate(-0.18f * env, 0.05f * env, -0.06f * env);
            pose.rotateDegrees(Axis.YP, (48.0f + 22.0f * sweep) * env);
            pose.rotateDegrees(Axis.ZP, -18.0f * env);
            pose.rotateDegrees(Axis.XP, 10.0f * env);
        }
    }
}
