package fogclient;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

/**
 * Fullscreen interactive Xaero-style Tactical World Map (opens on M key).
 * Features pan (left-drag), zoom (scroll wheel / +/-), player lock (R),
 * A1-H8 tactical sector grid, toxic zone coverage, white next safe zone,
 * 5-second gunfire blips, airdrops, teammates, and per-map fingerprint badge.
 */
public final class TaczWorldMapScreen extends Screen {
    private double centerX;
    private double centerZ;
    private float zoom = 1.0f;
    private boolean dragging = false;

    private record Btn(int x, int y, int w, int h, Runnable action) {
        boolean hit(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<Btn> buttons = new ArrayList<>();

    public TaczWorldMapScreen() {
        super(Component.literal("雾港封锁 · 战术大地图"));
        recenterOnMap();
    }

    private void recenterOnMap() {
        TaczMapData.MapCache c = TaczMapData.current();
        if (c != null) {
            centerX = c.ox;
            centerZ = c.oz;
        }
        zoom = 1.0f;
    }

    private void recenterOnPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            centerX = mc.player.getX();
            centerZ = mc.player.getZ();
            zoom = Math.max(zoom, 2.0f);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int mapBoxX() { return 18; }
    private int mapBoxY() { return 34; }
    private int mapBoxW() { return Math.max(120, this.width - 36); }
    private int mapBoxH() { return Math.max(120, this.height - 64); }

    private float pixelsPerBlock(TaczMapData.MapCache c) {
        int baseDim = Math.min(mapBoxW(), mapBoxH());
        return (baseDim / (float) c.span) * zoom;
    }

    private void clampCenter(TaczMapData.MapCache c) {
        double half = c.span * 0.55;
        centerX = Math.max(c.ox - half, Math.min(c.ox + half, centerX));
        centerZ = Math.max(c.oz - half, Math.min(c.oz + half, centerZ));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float delta) {
        buttons.clear();
        Minecraft mc = Minecraft.getInstance();
        Font font = this.font;
        TaczMapData.MapCache cache = TaczMapData.current();

        // Dark tactical fullscreen backdrop
        gfx.fill(0, 0, this.width, this.height, 0xE6060B12);

        if (cache == null) {
            gfx.centeredText(font, "尚未加载地图数据 · 请进入雾港封锁对局或训练场", this.width / 2, this.height / 2, 0xFF9EB4C8);
            return;
        }

        clampCenter(cache);

        // Top Header Bar
        gfx.fill(0, 0, this.width, 28, 0xF00B1420);
        gfx.fill(0, 28, this.width, 29, 0xCC3CE2FF);

        String modeLabel = cache.mapId == 0 ? "训练场" : cache.isTeam ? "4v4组队" : "单人混战";
        String headerTitle = "◆ 战术大地图 · " + cache.mapName + " [" + modeLabel + "]";
        gfx.text(font, headerTitle, 12, 10, 0xFFEAF6FF, true);

        int fpX = 18 + font.width(headerTitle);
        String fpBadge = cache.mapTag + " · FP:" + cache.fingerprint;
        int fpW = font.width(fpBadge) + 10;
        gfx.fill(fpX, 6, fpX + fpW, 22, 0xCC132638);
        TaczMinimapRenderer.drawOutline(gfx, fpX, 6, fpW, 16, 0xAA4BE8FF);
        gfx.text(font, fpBadge, fpX + 5, 10, 0xFF5CEEFF, false);

        // Zone countdown in header center-right
        if (TaczMapData.hasZone) {
            String act = TaczMapData.lastPhase ? "决胜圈" : TaczMapData.moving ? "正在收缩" : "等待收缩";
            String tStr = String.format("%d:%02d", TaczMapData.leftSec / 60, TaczMapData.leftSec % 60);
            String zoneTxt = String.format("第%d/6轮 %s %s · %dm→%dm",
                TaczMapData.phase, act, tStr, Math.round(TaczMapData.curR), Math.round(TaczMapData.nextR));
            int zCol = TaczMapData.lastPhase ? 0xFFFF6666 : TaczMapData.moving ? 0xFF4BE8FF : 0xFFDDFFEE;
            int zx = Math.max(fpX + fpW + 12, this.width / 2 - font.width(zoneTxt) / 2);
            if (zx + font.width(zoneTxt) < this.width - 175) {
                gfx.text(font, zoneTxt, zx, 10, zCol, true);
            }
        }

        // Top-right action buttons
        int bx = this.width - 10;
        bx -= 48; drawBtn(gfx, font, mouseX, mouseY, bx, 5, 48, 18, "关闭 M", this::onClose);
        bx -= 24; drawBtn(gfx, font, mouseX, mouseY, bx, 5, 20, 18, "+", () -> zoom = Math.min(6.0f, zoom * 1.25f));
        bx -= 24; drawBtn(gfx, font, mouseX, mouseY, bx, 5, 20, 18, "-", () -> zoom = Math.max(1.0f, zoom / 1.25f));
        bx -= 48; drawBtn(gfx, font, mouseX, mouseY, bx, 5, 44, 18, "全局 F", this::recenterOnMap);
        bx -= 48; drawBtn(gfx, font, mouseX, mouseY, bx, 5, 44, 18, "定位 R", this::recenterOnPlayer);

        // Map Viewport
        int vx = mapBoxX();
        int vy = mapBoxY();
        int vw = mapBoxW();
        int vh = mapBoxH();
        float vcx = vx + vw * 0.5f;
        float vcy = vy + vh * 0.5f;
        float ppb = pixelsPerBlock(cache);

        gfx.fill(vx, vy, vx + vw, vy + vh, 0xFF0A1018);
        gfx.enableScissor(vx, vy, vx + vw, vy + vh);

        // Arena pixel bounds on screen
        double minWX = cache.ox - cache.span * 0.5;
        double maxWX = cache.ox + cache.span * 0.5;
        double minWZ = cache.oz - cache.span * 0.5;
        double maxWZ = cache.oz + cache.span * 0.5;

        int sx0 = Math.round(vcx + (float) ((minWX - centerX) * ppb));
        int sx1 = Math.round(vcx + (float) ((maxWX - centerX) * ppb));
        int sy0 = Math.round(vcy + (float) ((minWZ - centerZ) * ppb));
        int sy1 = Math.round(vcy + (float) ((maxWZ - centerZ) * ppb));

        // 1. Base terrain DynamicTexture
        if (sx1 > sx0 && sy1 > sy0) {
            float maxUV = TaczMapData.uvSpanRatio();
            gfx.blit(TaczMapData.TERRAIN_TEX_ID, sx0, sy0, sx1, sy1, 0f, maxUV, 0f, maxUV);

            // 2. Toxic Zone + Next Safe Zone DynamicTexture
            if (TaczMapData.hasZone) {
                gfx.blit(TaczMapData.ZONE_TEX_ID, sx0, sy0, sx1, sy1, 0f, 1.0f, 0f, 1.0f);
            }

            // 3. A1-H8 Tactical Sector Grid (for 800x800 battlefields)
            if (cache.span == 800) {
                for (int i = 0; i <= 8; i++) {
                    int gx = Math.round(sx0 + (sx1 - sx0) * (i / 8.0f));
                    int gy = Math.round(sy0 + (sy1 - sy0) * (i / 8.0f));
                    int lineCol = (i == 0 || i == 8) ? 0xAA4BE8FF : 0x33B0D8F0;
                    gfx.fill(gx, sy0, gx + 1, sy1, lineCol);
                    gfx.fill(sx0, gy, sx1, gy + 1, lineCol);
                    if (i < 8) {
                        int colCx = Math.round(sx0 + (sx1 - sx0) * ((i + 0.5f) / 8.0f));
                        int rowCy = Math.round(sy0 + (sy1 - sy0) * ((i + 0.5f) / 8.0f));
                        gfx.centeredText(font, String.valueOf((char) ('A' + i)), colCx, Math.max(vy + 3, sy0 + 3), 0xBBCCEEFF);
                        gfx.text(font, String.valueOf(i + 1), Math.max(vx + 4, sx0 + 4), rowCy - 4, 0xBBCCEEFF, false);
                    }
                }
            } else {
                TaczMinimapRenderer.drawOutline(gfx, sx0, sy0, sx1 - sx0, sy1 - sy0, 0xAA4BE8FF);
            }
        }

        // 4. Yellow dashed guide line from player to Next Safe Zone
        if (mc.player != null && TaczMapData.hasZone && !TaczMapData.isInsideNextZone(mc.player.getX(), mc.player.getZ())) {
            double px = mc.player.getX(), pz = mc.player.getZ();
            double dx = TaczMapData.nextX - px, dz = TaczMapData.nextZ - pz;
            double dist = Math.hypot(dx, dz);
            if (dist > 1.0) {
                double edgeDist = Math.max(0.0, dist - TaczMapData.nextR);
                int steps = Math.max(2, (int) (edgeDist / 8.0));
                for (int s = 1; s < steps; s++) {
                    double d = s * 8.0;
                    int gx = Math.round(vcx + (float) ((px + dx / dist * d - centerX) * ppb));
                    int gy = Math.round(vcy + (float) ((pz + dz / dist * d - centerZ) * ppb));
                    gfx.fill(gx - 1, gy - 1, gx + 2, gy + 2, 0xEEFFE055);
                }
            }
        }

        // 5. Next Safe Zone center crosshair
        if (TaczMapData.hasZone) {
            int nx = Math.round(vcx + (float) ((TaczMapData.nextX - centerX) * ppb));
            int ny = Math.round(vcy + (float) ((TaczMapData.nextZ - centerZ) * ppb));
            gfx.fill(nx - 4, ny, nx + 5, ny + 1, 0xCCFFFFFF);
            gfx.fill(nx, ny - 4, nx + 1, ny + 5, 0xCCFFFFFF);
        }

        // 6. Active Airdrops
        for (FogPayloads.DropInfo drop : TaczMapData.drops) {
            int dx = Math.round(vcx + (float) ((drop.x() - centerX) * ppb));
            int dy = Math.round(vcy + (float) ((drop.z() - centerZ) * ppb));
            gfx.fill(dx - 4, dy - 1, dx + 5, dy + 2, 0xFF181000);
            gfx.fill(dx - 1, dy - 4, dx + 2, dy + 5, 0xFF181000);
            gfx.fill(dx - 3, dy - 1, dx + 4, dy + 2, 0xFFFFD84D);
            gfx.fill(dx - 1, dy - 3, dx + 2, dy + 4, 0xFFFFD84D);
            gfx.centeredText(font, "空投", dx, dy + 6, 0xFFFFE57F);
        }

        // 7. All 5-second gunfire locations across the entire battlefield
        float extraAge = TaczMapData.secondsSinceLastState();
        for (FogPayloads.PingInfo ping : TaczMapData.pings) {
            boolean isSelf = (ping.flags() & 2) != 0;
            if (isSelf) continue;
            float ageSec = ping.ageTicks() / 20.0f + extraAge;
            if (ageSec < 0f || ageSec > 5.0f) continue;

            float fade = Math.max(0f, Math.min(1f, 1.0f - ageSec / 5.0f));
            boolean sup = (ping.flags() & 1) != 0;
            int gx = Math.round(vcx + (float) ((ping.x() - centerX) * ppb));
            int gy = Math.round(vcy + (float) ((ping.z() - centerZ) * ppb));

            int rgb = sup ? 0xFF9933 : 0xFF2838;
            int coreCol = (Math.round(fade * 255) << 24) | rgb;
            int ringR = 3 + (int) ((ageSec * 6.0f) % 6.0f);
            int ringCol = (Math.round(fade * 180) << 24) | rgb;
            TaczMinimapRenderer.drawOutline(gfx, gx - ringR, gy - ringR, ringR * 2 + 1, ringR * 2 + 1, ringCol);
            gfx.fill(gx - 2, gy - 2, gx + 3, gy + 3, coreCol);
        }

        // 8. Teammates / Spectated Players
        for (FogPayloads.MateInfo mate : TaczMapData.mates) {
            int mx = Math.round(vcx + (float) ((mate.x() - centerX) * ppb));
            int my = Math.round(vcy + (float) ((mate.z() - centerZ) * ppb));
            int col = mate.team() == 1 ? 0xFFFF5555 : mate.team() == 2 ? 0xFF55B5FF : 0xFF55FF99;
            TaczMinimapRenderer.drawPlayerArrow(gfx, mx, my, mate.yaw(), col, 0xFFFFFFFF);
            gfx.centeredText(font, mate.name(), mx, my + 6, col);
        }

        // 9. Self Player Arrow
        if (mc.player != null) {
            int px = Math.round(vcx + (float) ((mc.player.getX() - centerX) * ppb));
            int py = Math.round(vcy + (float) ((mc.player.getZ() - centerZ) * ppb));
            TaczMinimapRenderer.drawPlayerArrow(gfx, px, py, mc.player.getYRot(), 0xFFFFFFFF, 0xFF3CE2FF);
            gfx.centeredText(font, "你", px, py + 7, 0xFF5CEEFF);
        }

        gfx.disableScissor();
        TaczMinimapRenderer.drawOutline(gfx, vx, vy, vw, vh, 0xAA3B5D7C);

        // Bottom Bar: Live cursor telemetry + Legend
        int botY = this.height - 24;
        gfx.fill(0, botY, this.width, this.height, 0xF00B1420);
        gfx.fill(0, botY, this.width, botY + 1, 0x883CE2FF);

        // Cursor world coordinates
        String cursorTxt;
        if (mouseX >= vx && mouseX <= vx + vw && mouseY >= vy && mouseY <= vy + vh) {
            double mwx = centerX + (mouseX - vcx) / ppb;
            double mwz = centerZ + (mouseY - vcy) / ppb;
            String sec = TaczMinimapRenderer.sectorName(cache, mwx, mwz);
            int distMe = mc.player != null ? (int) Math.round(Math.hypot(mwx - mc.player.getX(), mwz - mc.player.getZ())) : 0;
            String zoneTag = !TaczMapData.hasZone ? "" :
                TaczMapData.isOutsideCurrentZone(mwx, mwz) ? " · §d毒区覆盖" :
                TaczMapData.isInsideNextZone(mwx, mwz) ? " · §a新安全区" : " · §b当前安全区";
            cursorTxt = String.format("坐标 %d, %d · %s · 距你 %dm%s · 缩放 %.1fx",
                (int) Math.floor(mwx), (int) Math.floor(mwz), sec, distMe, zoneTag, zoom);
        } else {
            cursorTxt = String.format("左键拖动平移 · 滚轮缩放(%.1fx) · R 定位自身 · M / ESC 关闭", zoom);
        }
        gfx.text(font, cursorTxt, 12, botY + 8, 0xFFD2E6F8, false);

        // Right-aligned tactical legend
        String legend = "§5■毒区  §b○当前圈  §f○新安全区  §e◆空投  §c●5秒枪声";
        gfx.text(font, legend, this.width - font.width(legend) - 12, botY + 8, 0xFFFFFFFF, false);
    }

    private void drawBtn(GuiGraphicsExtractor gfx, Font font, int mx, int my, int x, int y, int w, int h, String label, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        gfx.fill(x, y, x + w, y + h, hov ? 0xDD1C3A54 : 0xCC122030);
        TaczMinimapRenderer.drawOutline(gfx, x, y, w, h, hov ? 0xFF4BE8FF : 0x883C5A76);
        gfx.centeredText(font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
        buttons.add(new Btn(x, y, w, h, action));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (Btn b : buttons) {
                if (b.hit(event.x(), event.y())) {
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    b.action.run();
                    return true;
                }
            }
            if (event.x() >= mapBoxX() && event.x() <= mapBoxX() + mapBoxW()
                && event.y() >= mapBoxY() && event.y() <= mapBoxY() + mapBoxH()) {
                dragging = true;
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            dragging = false;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        TaczMapData.MapCache c = TaczMapData.current();
        if (dragging && c != null) {
            float ppb = pixelsPerBlock(c);
            centerX -= dragX / ppb;
            centerZ -= dragY / ppb;
            clampCenter(c);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY > 0) zoom = Math.min(6.0f, zoom * 1.18f);
        else if (scrollY < 0) zoom = Math.max(1.0f, zoom / 1.18f);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (event.isEscape() || key == InputConstants.KEY_M) {
            this.onClose();
            return true;
        }
        if (key == InputConstants.KEY_R || key == InputConstants.KEY_SPACE) {
            recenterOnPlayer();
            return true;
        }
        if (key == InputConstants.KEY_F) {
            recenterOnMap();
            return true;
        }
        return super.keyPressed(event);
    }
}
