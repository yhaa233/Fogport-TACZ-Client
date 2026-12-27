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
    public static boolean holdAdsMode = false;

    public static int mag = 0;
    public static int maxMag = 0;
    public static int reserve = 0;
    public static int fireMode = 0;
    public static int scopeId = 0;
    public static int zoomStages = 1;

    public static String gunName = "";
    public static String zoomLabel = "1.0x";
    public static String ammoName = "";

    public static float targetZoom = 1.0f;
    public static float smoothZoom = 1.0f;
    public static float reloadProgress = 0.0f;

    // Smooth TACZ frame-interpolated recoil + spring recovery
    public static float recoilPitchQueue = 0.0f;
    public static float recoilYawQueue = 0.0f;
    public static float recoilRecoverPitch = 0.0f;
    public static float gunKickback = 0.0f;
    public static float crosshairBloom = 0.0f;

    // Hitmarker state (1=hit, 2=headshot, 3=kill)
    public static byte hitType = 0;
    public static float hitTimer = 0.0f;

    // 3D Weapon Inspect animation (V key)
    public static float inspectProgress = 0.0f;
    public static boolean inspecting = false;

    private static long lastFrameNanos = 0L;

    public static void reset() {
        active = false;
        handshakeSent = false;
        holdingGun = false;
        aiming = false;
        suppressed = false;
        hasLaser = false;
        reloading = false;
        mag = maxMag = reserve = 0;
        fireMode = scopeId = 0;
        zoomStages = 1;
        gunName = "";
        zoomLabel = "1.0x";
        ammoName = "";
        targetZoom = 1.0f;
        smoothZoom = 1.0f;
        reloadProgress = 0.0f;
        recoilPitchQueue = 0.0f;
        recoilYawQueue = 0.0f;
        recoilRecoverPitch = 0.0f;
        gunKickback = 0.0f;
        crosshairBloom = 0.0f;
        hitType = 0;
        hitTimer = 0.0f;
        inspecting = false;
        inspectProgress = 0.0f;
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

        mag = pkt.mag();
        maxMag = pkt.maxMag();
        reserve = pkt.reserve();
        fireMode = pkt.fireMode();
        scopeId = pkt.scopeId();
        zoomStages = Math.max(1, pkt.zoomStages());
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
            gunKickback = Math.min(1.0f, gunKickback + 0.65f);
            crosshairBloom = Math.min(14.0f, crosshairBloom + 4.5f);
            inspecting = false;
            inspectProgress = 0.0f;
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

    /** Called every render frame from CameraFovMixin for smooth 60-240fps TACZ physics. */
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
            return;
        }

        // Smooth TACZ optical ADS & variable focal zoom interpolation
        float zoomAlpha = 1.0f - (float) Math.exp(-16.0f * dt);
        smoothZoom += (targetZoom - smoothZoom) * zoomAlpha;
        if (Math.abs(targetZoom - smoothZoom) < 0.002f) smoothZoom = targetZoom;

        // Smooth TACZ camera recoil kick + gentle spring settle recovery
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.gui.screen() == null) {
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

        // Smooth decay for 3D gun kickback, crosshair bloom, hitmarker, inspect
        gunKickback *= (float) Math.exp(-18.0f * dt);
        if (gunKickback < 0.002f) gunKickback = 0.0f;

        crosshairBloom *= (float) Math.exp(-10.0f * dt);
        if (crosshairBloom < 0.05f) crosshairBloom = 0.0f;

        if (hitTimer > 0.0f) {
            hitTimer = Math.max(0.0f, hitTimer - dt);
            if (hitTimer == 0.0f) hitType = 0;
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
