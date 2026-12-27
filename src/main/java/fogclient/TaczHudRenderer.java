package fogclient;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class TaczHudRenderer {
    private static final String[] MODE_LABELS = {"全自动", "三连发", "半自动", "单发"};
    private static final int[] MODE_COLORS = {0xFFFF5E5E, 0xFFFFC845, 0xFF4BE38A, 0xFF54D8FF};

    /** Sleek tactical HP + Shield + Armor % bar directly above the hotbar, replacing vanilla hearts. */
    public static void renderHealthBar(GuiGraphicsExtractor gfx) {
        Minecraft mc = Minecraft.getInstance();
        if (!TaczState.active || mc.player == null || mc.player.isSpectator()) return;

        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int bw = 182;
        int bh = 12;
        int bx = w / 2 - bw / 2;
        int by = h - 38;
        Font font = mc.font;

        float maxHp = Math.max(1.0f, TaczState.maxHp);
        float hpFrac = Math.max(0.0f, Math.min(1.0f, TaczState.smoothHp / maxHp));
        float trailFrac = Math.max(hpFrac, Math.min(1.0f, TaczState.trailHp / maxHp));
        float shieldFrac = Math.max(0.0f, Math.min(1.0f, TaczState.shield / 50.0f));

        // Dark glass frame & border
        gfx.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xAA2E4660);
        gfx.fill(bx, by, bx + bw, by + bh, 0xD80A1019);

        // Trailing damage decay bar (orange-gold)
        int trailW = Math.round(bw * trailFrac);
        if (trailW > 0) {
            gfx.fill(bx, by, bx + trailW, by + bh, 0xFFE88635);
        }

        // Main health fill bar (emerald -> amber -> crimson)
        int hpW = Math.round(bw * hpFrac);
        int hpCol = hpFrac >= 0.60f ? 0xFF34D388 : hpFrac >= 0.30f ? 0xFFF5B73B : 0xFFFF4655;
        if (hpW > 0) {
            gfx.fill(bx, by, bx + hpW, by + bh, hpCol);
            // Subtle glossy top highlight
            gfx.fill(bx, by, bx + hpW, by + 2, 0x33FFFFFF);
        }

        // Tactical shield bar overlay (glowing cyan strip right above HP bar when shield > 0)
        if (shieldFrac > 0.0f) {
            int sw = Math.max(2, Math.round(bw * shieldFrac));
            gfx.fill(bx - 1, by - 5, bx + bw + 1, by - 1, 0xB80A1522);
            gfx.fill(bx, by - 4, bx + sw, by - 2, 0xFF4BE8FF);
        }

        // Left: Numeric HP (+ Shield)
        String hpText = TaczState.hp + " / " + TaczState.maxHp + (TaczState.shield > 0 ? " §b+" + TaczState.shield : "");
        gfx.text(font, hpText, bx + 5, by + 2, 0xFFFFFFFF, true);

        // Right: Armor % Damage Reduction (up to -60%)
        String armText = TaczState.armorPct > 0 ? "§b减伤 -" + TaczState.armorPct + "%" : "§7无护甲 0%";
        gfx.text(font, armText, bx + bw - font.width(armText) - 5, by + 2, 0xFFEBF6FF, true);
    }

    public static void render(GuiGraphicsExtractor gfx, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!TaczState.active || mc.player == null || mc.gui.screen() != null) return;

        int w = gfx.guiWidth();
        int h = gfx.guiHeight();
        int cx = w / 2;
        int cy = h / 2;
        Font font = mc.font;

        // 0. Directional Incoming Damage Indicator Arc (AAA FPS crimson chevron around crosshair)
        if (TaczState.dmgTimer > 0.0f) {
            float fade = Math.min(1.0f, TaczState.dmgTimer / 1.15f) * TaczState.dmgIntensity;
            int alpha = Math.min(235, Math.max(12, Math.round(fade * 235)));
            int arcCol = (alpha << 24) | 0xFF2233;
            int coreCol = (Math.min(255, alpha + 20) << 24) | 0xFF8899;
            // relAngleDeg: 0 = top (front), +90 = right, -90 = left, 180 = bottom (behind)
            double centerRad = Math.toRadians(TaczState.dmgAngleDeg - 90.0);
            int radius = 34;
            for (int deg = -20; deg <= 20; deg += 2) {
                double a = centerRad + Math.toRadians(deg);
                int thick = Math.abs(deg) <= 6 ? 3 : Math.abs(deg) <= 13 ? 2 : 1;
                double cos = Math.cos(a), sin = Math.sin(a);
                for (int r = radius - thick; r <= radius + thick; r++) {
                    int px = cx + (int) Math.round(cos * r);
                    int py = cy + (int) Math.round(sin * r);
                    gfx.fill(px, py, px + 2, py + 2, Math.abs(deg) <= 5 && r == radius ? coreCol : arcCol);
                }
            }
            // Subtle directional screen-edge crimson flash
            int edgeAlpha = Math.min(90, Math.round(fade * 90));
            if (edgeAlpha > 6) {
                int edgeCol = (edgeAlpha << 24) | 0xCC1020;
                float ang = TaczState.dmgAngleDeg;
                if (ang > 25 && ang < 155) gfx.fill(w - 10, 0, w, h, edgeCol);
                else if (ang < -25 && ang > -155) gfx.fill(0, 0, 10, h, edgeCol);
                if (Math.abs(ang) < 65) gfx.fill(0, 0, w, 8, edgeCol);
                else if (Math.abs(ang) > 115) gfx.fill(0, h - 8, w, h, edgeCol);
            }
        }

        // 1. TACZ Hitmarker (crisp X for hit / crimson double-X for headshot / gold-red for kill)
        if (TaczState.hitTimer > 0.0f && TaczState.hitType > 0) {
            int alpha = Math.min(255, (int) (Math.min(1.0f, TaczState.hitTimer / 0.14f) * 255));
            int col = TaczState.hitType == 3
                ? ((alpha << 24) | 0xFF3344)
                : TaczState.hitType == 2
                    ? ((alpha << 24) | 0xFF3848)
                    : ((alpha << 24) | 0xFFFFFF);
            int span = TaczState.hitType >= 2 ? 7 : 5;
            for (int d = 3; d <= span; d++) {
                gfx.fill(cx - d, cy - d, cx - d + 1, cy - d + 1, col);
                gfx.fill(cx + d, cy - d, cx + d + 1, cy - d + 1, col);
                gfx.fill(cx - d, cy + d, cx - d + 1, cy + d + 1, col);
                gfx.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, col);
            }
            if (TaczState.hitType >= 2) {
                int ringCol = ((alpha << 24) | (TaczState.hitType == 3 ? 0xFFD24D : 0xFF6677));
                for (int d = 8; d <= 10; d++) {
                    gfx.fill(cx - d, cy - d, cx - d + 1, cy - d + 1, ringCol);
                    gfx.fill(cx + d, cy - d, cx + d + 1, cy - d + 1, ringCol);
                    gfx.fill(cx - d, cy + d, cx - d + 1, cy + d + 1, ringCol);
                    gfx.fill(cx + d, cy + d, cx + d + 1, cy + d + 1, ringCol);
                }
            }
        }

        if (!TaczState.holdingGun) return;

        // 2. Dynamic TACZ Hipfire Crosshair (hidden cleanly while aiming down sights!)
        if (!TaczState.aiming) {
            double spd = mc.player.getDeltaMovement().horizontalDistance();
            float moveGap = (float) Math.min(10.0, spd * 28.0) + (mc.player.onGround() ? 0.0f : 5.0f);
            float laserTight = (TaczState.hasLaser ? 0.65f : 1.0f) * (TaczState.crouching ? 0.78f : 1.0f);
            int gap = Math.max(3, Math.round((5.0f + moveGap + TaczState.crosshairBloom) * laserTight));
            int len = 5;
            int col = TaczState.laserColor == 1 ? 0xCCFF5566 : TaczState.laserColor == 2 ? 0xCC55FF99 : TaczState.laserColor == 3 ? 0xCC55EEFF : 0xCCE8F7FF;
            int shadow = 0x70000000;

            // Top, Bottom, Left, Right dynamic bars
            gfx.fill(cx - 1, cy - gap - len - 1, cx + 1, cy - gap + 1, shadow);
            gfx.fill(cx, cy - gap - len, cx + 1, cy - gap, col);
            gfx.fill(cx - 1, cy + gap, cx + 1, cy + gap + len + 1, shadow);
            gfx.fill(cx, cy + gap, cx + 1, cy + gap + len, col);
            gfx.fill(cx - gap - len - 1, cy - 1, cx - gap + 1, cy + 1, shadow);
            gfx.fill(cx - gap - len, cy, cx - gap, cy + 1, col);
            gfx.fill(cx + gap, cy - 1, cx + gap + len + 1, cy + 1, shadow);
            gfx.fill(cx + gap, cy, cx + gap + len, cy + 1, col);
        }

        // 3. Center Reload Progress Bar (60fps smooth fill below crosshair)
        if (TaczState.reloading) {
            int bw = 64;
            int bh = 4;
            int bx = cx - bw / 2;
            int by = cy + 18;
            gfx.fill(bx - 1, by - 1, bx + bw + 1, by + bh + 1, 0xB8090E16);
            int fillW = Math.max(1, Math.min(bw, Math.round(bw * TaczState.reloadProgress)));
            gfx.fill(bx, by, bx + fillW, by + bh, 0xFF4BE8FF);
            gfx.centeredText(font, "装填中 " + Math.round(TaczState.reloadProgress * 100) + "%", cx, by + 7, 0xFFE5F6FF);
        }

        // 4. Bottom-Right TACZ Weapon & Fire-Control Card
        int cardW = 148;
        int cardH = 52;
        int x0 = w - cardW - 10;
        int y0 = h - cardH - 10;

        // Dark tactical glass panel + left cyan accent stripe
        gfx.fill(x0, y0, x0 + cardW, y0 + cardH, 0xA80C121D);
        gfx.fill(x0, y0, x0 + 2, y0 + cardH, 0xFF3BD8FF);
        gfx.fill(x0, y0, x0 + cardW, y0 + 1, 0x443BD8FF);

        // Line 1: Weapon Name + Suppressor/Laser/Crouch tags
        String title = TaczState.gunName;
        if (TaczState.suppressed) title += " §7[消音]";
        if (TaczState.hasLaser) title += (TaczState.laserColor == 1 ? " §c[红激]" : TaczState.laserColor == 2 ? " §a[绿激]" : " §b[青激]");
        if (TaczState.crouching) title += " §e[稳枪]";
        gfx.text(font, title, x0 + 7, y0 + 5, 0xFFEBF6FF, true);

        // Line 2: Big Ammo Readout + Fire Mode & Zoom Stage
        float ratio = TaczState.maxMag > 0 ? (float) TaczState.mag / TaczState.maxMag : 1.0f;
        int ammoCol = TaczState.mag == 0 ? 0xFFFF4040 : ratio <= 0.25f ? 0xFFFF7A45 : 0xFFFFFFFF;
        String ammoTxt = TaczState.mag + " / " + TaczState.reserve;
        gfx.text(font, ammoTxt, x0 + 7, y0 + 18, ammoCol, true);
        gfx.text(font, TaczState.ammoName, x0 + 7 + font.width(ammoTxt) + 5, y0 + 18, 0xFF9AAEC2, true);

        int fm = Math.max(0, Math.min(MODE_LABELS.length - 1, TaczState.fireMode));
        String modeStr = "[" + MODE_LABELS[fm] + "]";
        gfx.text(font, modeStr, x0 + 7, y0 + 30, MODE_COLORS[fm], true);

        String zoomStr = TaczState.zoomLabel + (TaczState.zoomStages > 1 ? " [N]" : "");
        int zCol = TaczState.aiming ? 0xFF55F2FF : 0xFFB0C8DC;
        gfx.text(font, zoomStr, x0 + cardW - font.width(zoomStr) - 6, y0 + 30, zCol, true);

        // Line 3: Compact TACZ Keybind Strip
        String adsMode = TaczState.holdAdsMode ? "按住镜" : "点按镜";
        String keys = "R换弹 B火控 Z改装 V检视 H" + adsMode;
        gfx.text(font, keys, x0 + 7, y0 + 41, 0xFF7D93A8, false);

        // Low ammo prompt near center
        if (TaczState.mag == 0 && !TaczState.reloading) {
            gfx.centeredText(font, "§c弹匣已空 · 按 [R] 换弹", cx, cy + 16, 0xFFFF5555);
        }
    }
}
