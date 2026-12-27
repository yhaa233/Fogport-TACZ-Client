package fogclient.mixin;

import fogclient.TaczState;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraFovMixin {
    @Inject(method = "calculateFov", at = @At("RETURN"), cancellable = true)
    private void fogclient$smoothOpticalZoom(float partialTick, CallbackInfoReturnable<Float> cir) {
        TaczState.stepFrame();
        if (!TaczState.active || TaczState.smoothZoom <= 1.002f) return;
        float baseFov = cir.getReturnValue();
        // True optical magnification with smooth TACZ FOV curve (clamped safely to [7.5, baseFov])
        float zoomed = Math.max(7.5f, baseFov / TaczState.smoothZoom);
        cir.setReturnValue(zoomed);
    }
}
