package fogclient;

import net.minecraft.client.Minecraft;

public final class TaczState {
    public static boolean active = false;
    public static boolean handshakeSent = false;
    public static boolean holdingGun = false;
    public static boolean aiming = false;
    public static boolean suppressed = false;
    public static boolean hasLaser = false;
    public static boolean reloading = false;
    public static boolean crouching = false;
    public static boolean holdAdsMode = false;

    public static int mag = 0;
    public static int maxMag = 0;
    public static int reserve = 0;
    public static int fireMode = 0;
    public static int scopeId = 0;
    public static int zoomStages = 1;
    public static int laserColor = 0;
    public static int gunClass = 0;

    public static String gunName = "";
    public static String zoomLabel = "1.0x";
    public static String ammoName = "";

    public static float targetZoom = 1.0f;
    public static float smoothZoom = 1.0f;
    public static float reloadProgress = 0.0f;

    // Smooth TACZ frame-interpolated recoil, kickback, sprint pose, bolt cycle, inspect
    public static float recoilPitchQueue = 0.0f;
    public static float recoilYawQueue = 0.0f;
    public static float recoilRecoverPitch = 0.0f;
    public static float gunKickback = 0.0f;
    public static float sprintBlend = 0.0f;
    public static float boltProgress = 0.0f;
    public static boolean boltCycling = false;
    public static float crosshairBloom = 0.0f;

    public static byte hitType = 0;
    public static float hitTimer = 0.0f;

    // Directional incoming damage indicator (relAngleDeg: 0=front, +90=right, -90=left, 180=behind)
    public static float dmgAngleDeg = 0.0f;
    public static float dmgTimer = 0.0f;
    public static float dmgIntensity = 0.0f;

    // Player vitals for tactical hotbar HP bar (replaces vanilla hearts)
    public static int hp = 100;
    public static int maxHp = 100;
    public static int shield = 0;
    public static int armorPct = 0;
    public static float smoothHp = 100.0f;
    public static float trailHp = 100.0f;

    public static float inspectProgress = 0.0f;
    public static boolean inspecting = false;

    public static FogPayloads.RefitPayload latestRefit = null;

    private static long lastFrameNanos = 0L;

    public static void reset() {
        active = false;
        handshakeSent = false;
        holdingGun = false;
        aiming = false;
        suppressed = false;
        hasLaser = false;
        reloading = false;
        crouching = false;
        mag = maxMag = reserve = 0;
        fireMode = scopeId = laserColor = gunClass = 0;
        zoomStages = 1;
        gunName = "";
        zoomLabel = "1.0x";
        ammoName = "";
        targetZoom = 1.0f;
        smoothZoom = 1.0f;
        reloadProgress = 0.0f;
        recoilPitchQueue = recoilYawQueue = recoilRecoverPitch = 0.0f;
        gunKickback = sprintBlend = boltProgress = crosshairBloom = 0.0f;
        boltCycling = false;
        hitType = 0;
        hitTimer = 0.0f;
        dmgAngleDeg = 0.0f;
        dmgTimer = 0.0f;
        dmgIntensity = 0.0f;
        hp = 100;
        maxHp = 100;
        shield = 0;
        armorPct = 0;
        smoothHp = 100.0f;
        trailHp = 100.0f;
        inspecting = false;
        inspectProgress = 0.0f;
        latestRefit = null;
        lastFrameNanos = 0L;
    }

    public static void applyHud(FogPayloads.HudPayload pkt) {
        active = true;
        int f = pkt.flags();
        boolean wasHolding = holdingGun;
        holdingGun = (f & 1) != 0;
        aiming = (f & 2) != 0;
        suppressed = (f & 4) != 0;
        hasLaser = (f & 8) != 0;
        reloading = (f & 16) != 0;
        crouching = (f & 32) != 0;

        mag = pkt.mag();
        maxMag = pkt.maxMag();
        reserve = pkt.reserve();
        fireMode = pkt.fireMode();
        scopeId = pkt.scopeId();
        zoomStages = Math.max(1, pkt.zoomStages());
        laserColor = pkt.laserColor();
        gunClass = pkt.gunClass();
        targetZoom = holdingGun && aiming ? Math.max(1.0f, pkt.targetZoom()) : 1.0f;
        reloadProgress = pkt.reloadProgress();
        gunName = pkt.gunName();
        zoomLabel = pkt.zoomLabel();
        ammoName = pkt.ammoName();

        if (!holdingGun || aiming || reloading || !wasHolding) {
            inspecting = false;
            inspectProgress = 0.0f;
        }

        if (pkt.recoilPitch() > 0.001f || Math.abs(pkt.recoilYaw()) > 0.001f) {
            recoilPitchQueue += pkt.recoilPitch();
            recoilYawQueue += pkt.recoilYaw();
            recoilRecoverPitch = Math.min(2.6f, recoilRecoverPitch + pkt.recoilPitch() * 0.42f);
            gunKickback = Math.min(1.0f, gunKickback + 0.68f);
            crosshairBloom = Math.min(14.0f, crosshairBloom + 4.5f);
            inspecting = false;
            inspectProgress = 0.0f;
            // Eject brass shell casing particle!
            TaczEffects.ejectShellCasing();
            // Trigger bolt-action animation for Snipers (gunClass == 3)
            if (gunClass == 3) {
                boltCycling = true;
                boltProgress = 0.0f;
            }
        }

        if (pkt.hitEvent() > 0) {
            hitType = pkt.hitEvent();
            hitTimer = pkt.hitEvent() >= 3 ? 0.38f : pkt.hitEvent() == 2 ? 0.30f : 0.22f;
        }
    }

    public static void startInspect() {
        if (!active || !holdingGun || aiming || reloading) return;
        inspecting = true;
        inspectProgress = 0.0f;
    }

    public static void stepFrame() {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
            return;
        }
        float dt = Math.min(0.05f, Math.max(0.0005f, (now - lastFrameNanos) / 1_000_000_000.0f));
        lastFrameNanos = now;

        if (!active) {
            smoothZoom = 1.0f;
            sprintBlend = 0.0f;
            return;
        }

        float zoomAlpha = 1.0f - (float) Math.exp(-16.0f * dt);
        smoothZoom += (targetZoom - smoothZoom) * zoomAlpha;
        if (Math.abs(targetZoom - smoothZoom) < 0.002f) smoothZoom = targetZoom;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.gui.screen() == null) {
            // Tactical sprint pose blend
            float targetSprint = (holdingGun && mc.player.isSprinting() && !aiming && !reloading && !inspecting && gunKickback < 0.05f) ? 1.0f : 0.0f;
            sprintBlend += (targetSprint - sprintBlend) * (1.0f - (float) Math.exp(-13.0f * dt));

            // Smooth TACZ camera recoil kick + spring settle recovery
            float kickStep = 1.0f - (float) Math.exp(-34.0f * dt);
            float dp = recoilPitchQueue * kickStep;
            float dy = recoilYawQueue * kickStep;
            recoilPitchQueue -= dp;
            recoilYawQueue -= dy;

            float recov = 0.0f;
            if (recoilPitchQueue < 0.05f && recoilRecoverPitch > 0.001f) {
                float rStep = 1.0f - (float) Math.exp(-8.5f * dt);
                recov = recoilRecoverPitch * rStep;
                recoilRecoverPitch -= recov;
            }

            float deltaPitch = -dp + recov;
            if (Math.abs(deltaPitch) > 0.0005f || Math.abs(dy) > 0.0005f) {
                float nextX = Math.max(-89.0f, Math.min(89.0f, mc.player.getXRot() + deltaPitch));
                mc.player.setXRot(nextX);
                mc.player.setYRot(mc.player.getYRot() + dy);
            }
        }

        gunKickback *= (float) Math.exp(-18.0f * dt);
        if (gunKickback < 0.002f) gunKickback = 0.0f;

        crosshairBloom *= (float) Math.exp(-10.0f * dt);
        if (crosshairBloom < 0.05f) crosshairBloom = 0.0f;

        if (hitTimer > 0.0f) {
            hitTimer = Math.max(0.0f, hitTimer - dt);
            if (hitTimer == 0.0f) hitType = 0;
        }

        if (dmgTimer > 0.0f) {
            dmgTimer = Math.max(0.0f, dmgTimer - dt);
        }

        // Smooth tactical HP bar & trailing damage bar
        float hpAlpha = 1.0f - (float) Math.exp(-14.0f * dt);
        smoothHp += (hp - smoothHp) * hpAlpha;
        if (Math.abs(hp - smoothHp) < 0.05f) smoothHp = hp;
        if (trailHp > smoothHp) {
            trailHp = Math.max(smoothHp, trailHp - 28.0f * dt);
        } else {
            trailHp = smoothHp;
        }

        if (boltCycling) {
            boltProgress += dt / 0.55f;
            if (boltProgress >= 1.0f) {
                boltCycling = false;
                boltProgress = 0.0f;
            }
        }

        if (inspecting) {
            inspectProgress += dt / 2.6f;
            if (inspectProgress >= 1.0f) {
                inspecting = false;
                inspectProgress = 0.0f;
            }
        }
    }
}
