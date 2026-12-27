package fogclient;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Top-left Xaero-style tactical minimap HUD:
 * - Real-time battlefield terrain isolated per map fingerprint (#M0..#M6)
 * - Current toxic/poison zone coverage + glowing cyan boundary + crisp white Next Safe Zone
 * - Airdrops, 4v4 teammates / spectated players, player heading arrow
 * - Recent 5-second gunfire direction indicator within 100m (in-map pulse + perimeter directional arrow + threat banner)
 */
public final class TaczMinimapRenderer {
    private static final int MAP_SIZE = 112;
    private static final float VIEW_RADIUS_BLOCKS = 72.0f; // 144m across -> 100m gunfire clearly shows on border & inside
    private static final float GUNFIRE_RANGE_M = 100.0f;
    private static final float GUNFIRE_TTL_SEC = 5.0f;

    public static void render(GuiGraphicsExtractor gfx, DeltaTracker delta) {
        if (!TaczState.active || !TaczMapData.hasMap()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (mc.gui.screen() instanceof TaczWorldMapScreen) return;

        TaczMapData.MapCache cache = TaczMapData.current();
        if (cache == null) return;

        Font font = mc.font;
        double px = mc.player.getX();
        double py = mc.player.getY();
        double pz = mc.player.getZ();
        float yawDeg = mc.player.getYRot();

        int frameX = 8;
        int frameY = 8;
        int headerH = 14;
        int footerH = 22;
        int mapX = frameX + 2;
        int mapY = frameY + headerH + 2;
        int frameW = MAP_SIZE + 4;
        int frameH = headerH + MAP_SIZE + footerH + 5;

        boolean inToxic = TaczMapData.isOutsideCurrentZone(px, pz);
        int borderCol = inToxic ? 0xFFEE44DD : 0xCC3CE2FF;

        // Outer tactical glass panel
        gfx.fill(frameX, frameY, frameX + frameW, frameY + frameH, 0xCC091019);
        drawOutline(gfx, frameX, frameY, frameW, frameH, borderCol);

        // Header bar: Map name + isolated fingerprint badge (#M1..#M6 / #M0)
        gfx.fill(frameX + 1, frameY + 1, frameX + frameW - 1, frameY + headerH + 1, 0xDD0F1A28);
        String title = cache.mapName;
        if (font.width(title) > 74) title = title.substring(0, Math.min(title.length(), 6));
        gfx.text(font, title, frameX + 5, frameY + 4, 0xFFEAF6FF, true);
        String tag = cache.mapTag;
        int tagW = font.width(tag);
        int tagCol = cache.isTeam ? 0xFFE088FF : cache.mapId == 0 ? 0xFF88CCFF : 0xFF4BE8FF;
        gfx.text(font, tag, frameX + frameW - tagW - 4, frameY + 4, tagCol, true);

        // Clipped minimap viewport
        gfx.fill(mapX, mapY, mapX + MAP_SIZE, mapY + MAP_SIZE, 0xFF0E151E);
        gfx.enableScissor(mapX, mapY, mapX + MAP_SIZE, mapY + MAP_SIZE);

        float viewR = cache.mapId == 0 ? 48.0f : VIEW_RADIUS_BLOCKS;
        float u0 = TaczMapData.worldToU(px - viewR);
        float u1 = TaczMapData.worldToU(px + viewR);
        float v0 = TaczMapData.worldToV(pz - viewR);
        float v1 = TaczMapData.worldToV(pz + viewR);

        // 1. Base terrain texture (clamped smoothly to map bounds)
        blitClamped(gfx, TaczMapData.TERRAIN_TEX_ID, mapX, mapY, MAP_SIZE, u0, u1, v0, v1, 0f, TaczMapData.uvSpanRatio());

        // 2. Dynamic Toxic Zone + Next Safe Zone overlay texture
        if (TaczMapData.hasZone) {
            float zu0 = TaczMapData.worldToZoneU(px - viewR);
            float zu1 = TaczMapData.worldToZoneU(px + viewR);
            float zv0 = TaczMapData.worldToZoneV(pz - viewR);
            float zv1 = TaczMapData.worldToZoneV(pz + viewR);
            blitClamped(gfx, TaczMapData.ZONE_TEX_ID, mapX, mapY, MAP_SIZE, zu0, zu1, zv0, zv1, 0f, 1.0f);
        }

        float cx = mapX + MAP_SIZE * 0.5f;
        float cy = mapY + MAP_SIZE * 0.5f;
        float pxPerBlock = (MAP_SIZE * 0.5f) / viewR;

        // 3. Yellow dashed guide line to Next Safe Zone when outside it
        if (TaczMapData.hasZone && !TaczMapData.isInsideNextZone(px, pz)) {
            double dx = TaczMapData.nextX - px;
            double dz = TaczMapData.nextZ - pz;
            double dist = Math.hypot(dx, dz);
            if (dist > 1.0) {
                double targetDist = Math.max(0.0, dist - TaczMapData.nextR);
                double steps = Math.min(viewR * 1.4, targetDist) / 5.0;
                for (int s = 1; s <= (int) steps; s++) {
                    double d = s * 5.0;
                    int gx = Math.round(cx + (float) (dx / dist * d * pxPerBlock));
                    int gy = Math.round(cy + (float) (dz / dist * d * pxPerBlock));
                    gfx.fill(gx - 1, gy - 1, gx + 1, gy + 1, 0xDDFFE055);
                }
            }
        }

        // 4. Active Airdrops (golden diamond)
        for (FogPayloads.DropInfo drop : TaczMapData.drops) {
            int dx = Math.round(cx + (float) ((drop.x() - px) * pxPerBlock));
            int dy = Math.round(cy + (float) ((drop.z() - pz) * pxPerBlock));
            if (dx >= mapX - 4 && dx <= mapX + MAP_SIZE + 4 && dy >= mapY - 4 && dy <= mapY + MAP_SIZE + 4) {
                gfx.fill(dx - 3, dy - 1, dx + 4, dy + 2, 0xFF201800);
                gfx.fill(dx - 1, dy - 3, dx + 2, dy + 4, 0xFF201800);
                gfx.fill(dx - 2, dy - 1, dx + 3, dy + 2, 0xFFFFD84D);
                gfx.fill(dx - 1, dy - 2, dx + 2, dy + 3, 0xFFFFD84D);
            }
        }

        // 5. Teammates (4v4) or Spectated Living Players
        for (FogPayloads.MateInfo mate : TaczMapData.mates) {
            int mx = Math.round(cx + (float) ((mate.x() - px) * pxPerBlock));
            int my = Math.round(cy + (float) ((mate.z() - pz) * pxPerBlock));
            int col = mate.team() == 1 ? 0xFFFF5555 : mate.team() == 2 ? 0xFF55B5FF : 0xFF55FF99;
            if (mx >= mapX - 3 && mx <= mapX + MAP_SIZE + 3 && my >= mapY - 3 && my <= mapY + MAP_SIZE + 3) {
                gfx.fill(mx - 2, my - 2, mx + 3, my + 3, 0xFF0A1018);
                gfx.fill(mx - 1, my - 1, mx + 2, my + 2, col);
            }
        }

        // 6. In-map 5-second gunfire pulsing blips (within 100m)
        float extraAge = TaczMapData.secondsSinceLastState();
        float nearestDist = 999f;
        double nearestDx = 0, nearestDz = 0;

        for (FogPayloads.PingInfo ping : TaczMapData.pings) {
            boolean isSelf = (ping.flags() & 2) != 0;
            if (isSelf) continue;
            float ageSec = ping.ageTicks() / 20.0f + extraAge;
            if (ageSec < 0f || ageSec > GUNFIRE_TTL_SEC) continue;

            double dx = ping.x() - px;
            double dz = ping.z() - pz;
            double dist = Math.hypot(dx, dz);
            if (dist > GUNFIRE_RANGE_M) continue;

            if (dist < nearestDist) {
                nearestDist = (float) dist;
                nearestDx = dx;
                nearestDz = dz;
            }

            float fade = Math.max(0f, Math.min(1f, 1.0f - ageSec / GUNFIRE_TTL_SEC));
            boolean suppressed = (ping.flags() & 1) != 0;
            int gx = Math.round(cx + (float) (dx * pxPerBlock));
            int gy = Math.round(cy + (float) (dz * pxPerBlock));

            if (gx >= mapX - 5 && gx <= mapX + MAP_SIZE + 5 && gy >= mapY - 5 && gy <= mapY + MAP_SIZE + 5) {
                int alpha = Math.round(fade * 235);
                int rgb = suppressed ? 0xFF9933 : (dist < 40.0 ? 0xFF2233 : 0xFF5522);
                int coreCol = (alpha << 24) | rgb;
                int pulseR = 2 + (int) ((ageSec * 5.0f) % 4.0f);
                int ringAlpha = Math.round(fade * 150);
                int ringCol = (ringAlpha << 24) | rgb;
                drawOutline(gfx, gx - pulseR, gy - pulseR, pulseR * 2 + 1, pulseR * 2 + 1, ringCol);
                gfx.fill(gx - 1, gy - 1, gx + 2, gy + 2, coreCol);
            }
        }

        // 7. Player directional arrow at minimap center
        drawPlayerArrow(gfx, cx, cy, yawDeg, 0xFFFFFFFF, 0xFF3CE2FF);

        gfx.disableScissor();

        // Subtle inner border around map square
        drawOutline(gfx, mapX, mapY, MAP_SIZE, MAP_SIZE, 0x8835506A);

        // 8. Perimeter directional arrows for recent 5-second gunfire within 100m!
        float half = MAP_SIZE * 0.5f - 2.0f;
        for (FogPayloads.PingInfo ping : TaczMapData.pings) {
            boolean isSelf = (ping.flags() & 2) != 0;
            if (isSelf) continue;
            float ageSec = ping.ageTicks() / 20.0f + extraAge;
            if (ageSec < 0f || ageSec > GUNFIRE_TTL_SEC) continue;

            double dx = ping.x() - px;
            double dz = ping.z() - pz;
            double dist = Math.hypot(dx, dz);
            if (dist < 1.5 || dist > GUNFIRE_RANGE_M) continue;

            double ux = dx / dist;
            double uz = dz / dist;
            double scaleToEdge = half / Math.max(Math.abs(ux), Math.abs(uz));
            float ex = (float) (cx + ux * scaleToEdge);
            float ey = (float) (cy + uz * scaleToEdge);

            float fade = Math.max(0f, Math.min(1f, 1.0f - ageSec / GUNFIRE_TTL_SEC));
            boolean suppressed = (ping.flags() & 1) != 0;
            int alpha = Math.round((0.35f + 0.65f * fade) * 255f);
            int rgb = suppressed ? 0xFFAA33 : (dist < 35.0 ? 0xFF1F33 : dist < 70.0 ? 0xFF5522 : 0xFF9922);
            int arrowCol = (alpha << 24) | rgb;
            int outlineCol = (Math.round(fade * 210f) << 24) | 0x1A0004;

            // Angle pointing from center outward along (ux, uz); 0 rad = up (-Y)
            float rad = (float) Math.atan2(ux, -uz);
            drawDirectionalChevron(gfx, ex, ey, rad, arrowCol, outlineCol);
        }

        // 9. Xaero-style N / E / S / W compass markers
        drawCompassPip(gfx, font, Math.round(cx), mapY - 1, "N", 0xFFFF6666);
        drawCompassPip(gfx, font, Math.round(cx), mapY + MAP_SIZE - 5, "S", 0xFFB8CCE0);
        drawCompassPip(gfx, font, mapX + MAP_SIZE - 3, Math.round(cy) - 3, "E", 0xFFB8CCE0);
        drawCompassPip(gfx, font, mapX + 3, Math.round(cy) - 3, "W", 0xFFB8CCE0);

        // 10. Footer telemetry: coords + zone countdown + [M] hint
        int footY = mapY + MAP_SIZE + 3;
        String coords = String.format("%d, %d, %d", (int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz));
        gfx.text(font, coords, frameX + 4, footY, 0xFFD2E4F5, false);

        String sector = sectorName(cache, px, pz);
        gfx.text(font, sector, frameX + frameW - font.width(sector) - 4, footY, 0xFF7CA4C4, false);

        int footY2 = footY + 10;
        if (TaczMapData.hasZone) {
            if (inToxic) {
                int gap = TaczMapData.distToNextZone(px, pz);
                gfx.text(font, "毒区! 距圈" + gap + "m", frameX + 4, footY2, 0xFFFF66EE, false);
            } else {
                String act = TaczMapData.lastPhase ? "决胜" : TaczMapData.moving ? "缩圈" : "待缩";
                String tStr = String.format("%d:%02d", TaczMapData.leftSec / 60, TaczMapData.leftSec % 60);
                gfx.text(font, act + " " + tStr, frameX + 4, footY2, TaczMapData.moving ? 0xFF4BE8FF : 0xFFE6F4FF, false);
            }
        } else {
            gfx.text(font, "FP:" + (cache.fingerprint % 100000), frameX + 4, footY2, 0xFF7C9CB8, false);
        }
        String mHint = "[M]大地图";
        gfx.text(font, mHint, frameX + frameW - font.width(mHint) - 4, footY2, 0xFF88D8FF, false);

        // 11. Nearest 5s / 100m gunfire direction callout pill right below the minimap!
        if (nearestDist <= GUNFIRE_RANGE_M) {
            int pillY = frameY + frameH + 3;
            String dirCn = bearingChinese(nearestDx, nearestDz);
            String warn = String.format("▲ 枪声 %s %dm", dirCn, Math.round(nearestDist));
            gfx.fill(frameX, pillY, frameX + frameW, pillY + 13, 0xDD2A0810);
            drawOutline(gfx, frameX, pillY, frameW, 13, 0xEEFF3344);
            gfx.centeredText(font, warn, frameX + frameW / 2, pillY + 3, 0xFFFF6666);
        }
    }

    public static void blitClamped(GuiGraphicsExtractor gfx, net.minecraft.resources.Identifier tex,
                                   int x, int y, int size,
                                   float u0, float u1, float v0, float v1,
                                   float minUV, float maxUV) {
        if (u1 <= minUV || u0 >= maxUV || v1 <= minUV || v0 >= maxUV) return;
        float cu0 = Math.max(minUV, u0);
        float cu1 = Math.min(maxUV, u1);
        float cv0 = Math.max(minUV, v0);
        float cv1 = Math.min(maxUV, v1);

        float invDU = 1.0f / (u1 - u0);
        float invDV = 1.0f / (v1 - v0);
        int dx0 = Math.round(x + (cu0 - u0) * invDU * size);
        int dx1 = Math.round(x + (cu1 - u0) * invDU * size);
        int dy0 = Math.round(y + (cv0 - v0) * invDV * size);
        int dy1 = Math.round(y + (cv1 - v0) * invDV * size);
        if (dx1 > dx0 && dy1 > dy0) {
            gfx.blit(tex, dx0, dy0, dx1, dy1, cu0, cu1, cv0, cv1);
        }
    }

    public static void drawPlayerArrow(GuiGraphicsExtractor gfx, float cx, float cy, float yawDeg, int fillCol, int accentCol) {
        // MC yaw: 0=+Z (south/down), 90=-X (west/left), 180=-Z (north/up), 270=+X (east/right)
        // Arrow tip drawn pointing up (-Y), so rotate by (yaw + 180) degrees clockwise!
        float rad = (float) Math.toRadians(yawDeg + 180.0f);
        var pose = gfx.pose();
        pose.pushMatrix();
        pose.translate(cx, cy);
        pose.rotate(rad);
        // Dark outline
        gfx.fill(-1, -6, 2, 4, 0xFF060B12);
        gfx.fill(-3, -2, 4, 3, 0xFF060B12);
        gfx.fill(-4, 1, 5, 4, 0xFF060B12);
        // Crisp arrow body
        gfx.fill(0, -5, 1, 2, fillCol);
        gfx.fill(-1, -3, 2, 1, fillCol);
        gfx.fill(-2, -1, 3, 2, fillCol);
        gfx.fill(-3, 1, -1, 3, accentCol);
        gfx.fill(2, 1, 4, 3, accentCol);
        pose.popMatrix();
    }

    private static void drawDirectionalChevron(GuiGraphicsExtractor gfx, float x, float y, float rad, int col, int outline) {
        var pose = gfx.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.rotate(rad);
        // Pointing outward (-Y)
        gfx.fill(-1, -5, 2, 3, outline);
        gfx.fill(-4, -1, 5, 3, outline);
        gfx.fill(0, -4, 1, 1, col);
        gfx.fill(-2, -2, 3, 1, col);
        gfx.fill(-3, 0, 4, 2, col);
        pose.popMatrix();
    }

    private static void drawCompassPip(GuiGraphicsExtractor gfx, Font font, int cx, int y, String ch, int col) {
        int w = font.width(ch);
        gfx.fill(cx - w / 2 - 1, y - 1, cx + w / 2 + 2, y + 8, 0xAA070D14);
        gfx.text(font, ch, cx - w / 2, y, col, false);
    }

    public static void drawOutline(GuiGraphicsExtractor gfx, int x, int y, int w, int h, int col) {
        gfx.fill(x, y, x + w, y + 1, col);
        gfx.fill(x, y + h - 1, x + w, y + h, col);
        gfx.fill(x, y, x + 1, y + h, col);
        gfx.fill(x + w - 1, y, x + w, y + h, col);
    }

    public static String sectorName(TaczMapData.MapCache c, double wx, double wz) {
        if (c.mapId == 0) return "训练区";
        int gx = Math.max(0, Math.min(7, (int) Math.floor((wx - (c.ox - 400.0)) / 100.0)));
        int gz = Math.max(0, Math.min(7, (int) Math.floor((wz - (c.oz - 400.0)) / 100.0)));
        return "" + (char) ('A' + gx) + (1 + gz);
    }

    private static String bearingChinese(double dx, double dz) {
        // North = -Z, East = +X, South = +Z, West = -X
        double deg = Math.toDegrees(Math.atan2(dx, -dz));
        if (deg < 0) deg += 360.0;
        String[] dirs = {"北", "东北", "东", "东南", "南", "西南", "西", "西北"};
        int idx = (int) Math.round(deg / 45.0) & 7;
        return dirs[idx];
    }
}
