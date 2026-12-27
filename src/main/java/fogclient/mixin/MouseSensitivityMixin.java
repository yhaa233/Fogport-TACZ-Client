package fogclient.mixin;

import fogclient.TaczState;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseSensitivityMixin {
    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;

    @Inject(method = "turnPlayer", at = @At("HEAD"))
    private void fogclient$dampScopeSensitivity(double movementTime, CallbackInfo ci) {
        if (!TaczState.active || TaczState.smoothZoom <= 1.05f) return;
        double damp = 1.0 / Math.pow(TaczState.smoothZoom, 0.72);
        this.accumulatedDX *= damp;
        this.accumulatedDY *= damp;
    }
}
