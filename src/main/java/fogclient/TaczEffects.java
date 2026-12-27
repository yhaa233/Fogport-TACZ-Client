package fogclient;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Client-side 3D Laser Sight beam/dot & brass shell casing ejection (100% Sodium & Iris Shader compatible!). */
public final class TaczEffects {
    private static final DustParticleOptions LASER_RED = new DustParticleOptions(0xFF2838, 0.36f);
    private static final DustParticleOptions LASER_GREEN = new DustParticleOptions(0x28FF72, 0.36f);
    private static final DustParticleOptions LASER_CYAN = new DustParticleOptions(0x36EEFF, 0.36f);
    private static final DustParticleOptions BEAM_RED = new DustParticleOptions(0xFF2838, 0.16f);
    private static final DustParticleOptions BEAM_GREEN = new DustParticleOptions(0x28FF72, 0.16f);
    private static final DustParticleOptions BEAM_CYAN = new DustParticleOptions(0x36EEFF, 0.16f);
    private static final DustParticleOptions BRASS_SHELL = new DustParticleOptions(0xF5C242, 0.34f);

    public static void tickLaser(Minecraft mc) {
        if (!TaczState.active || !TaczState.holdingGun || TaczState.laserColor <= 0 || TaczState.reloading) return;
        if (mc.player == null || mc.level == null || mc.gui.screen() != null) return;

        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();

        // Raycast laser impact point up to 55 blocks
        Vec3 targetEnd = eye.add(look.scale(55.0));
        var hit = mc.level.clip(new ClipContext(eye, targetEnd, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        Vec3 end = hit.getType() == HitResult.Type.MISS ? targetEnd : hit.getLocation().subtract(look.scale(0.06));
        double dist = eye.distanceTo(end);

        DustParticleOptions dotOpt = TaczState.laserColor == 1 ? LASER_RED : TaczState.laserColor == 2 ? LASER_GREEN : LASER_CYAN;
        DustParticleOptions beamOpt = TaczState.laserColor == 1 ? BEAM_RED : TaczState.laserColor == 2 ? BEAM_GREEN : BEAM_CYAN;

        // Impact dot on target surface
        if (hit.getType() != HitResult.Type.MISS) {
            mc.level.addParticle(dotOpt, end.x, end.y, end.z, 0, 0, 0);
        }

        // Crisp beam pips originating from right-side rail towards impact point
        Vec3 origin = TaczState.aiming
            ? eye.add(look.scale(0.85)).add(right.scale(0.06)).add(0, -0.06, 0)
            : eye.add(look.scale(0.85)).add(right.scale(0.24)).add(0, -0.14, 0);
        Vec3 beamVec = end.subtract(origin);
        double maxBeam = Math.min(dist, 24.0);
        int steps = Math.max(2, Math.min(8, (int) (maxBeam / 2.6)));
        for (int i = 1; i <= steps; i++) {
            double frac = (double) i / (steps + 1) * (maxBeam / Math.max(0.5, dist));
            Vec3 p = origin.add(beamVec.scale(frac));
            mc.level.addParticle(beamOpt, p.x, p.y, p.z, 0, 0, 0);
        }
    }

    public static void ejectShellCasing() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 look = mc.player.getLookAngle();
        Vec3 right = look.cross(new Vec3(0, 1, 0));
        if (right.lengthSqr() < 1e-4) right = new Vec3(1, 0, 0);
        else right = right.normalize();

        Vec3 port = eye.add(look.scale(0.58)).add(right.scale(TaczState.aiming ? 0.14 : 0.28)).add(0, -0.12, 0);
        Vec3 vel = right.scale(0.18 + Math.random() * 0.06).add(0, 0.07 + Math.random() * 0.04, 0).subtract(look.scale(0.04));
        mc.level.addParticle(BRASS_SHELL, port.x, port.y, port.z, vel.x, vel.y, vel.z);
        mc.level.addParticle(ParticleTypes.CRIT, port.x, port.y, port.z, vel.x * 1.4, vel.y * 1.2, vel.z * 1.4);
    }
}
