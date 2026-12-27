package fogclient;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;

/**
 * TACZ-inspired standalone 3D Gunsmith Refit Screen (opens on Z key).
 * Features live 3D weapon preview, 6 clickable attachment category nodes, horizontal attachment picker,
 * and live hover-preview TACZ GunPropertyDiagrams (green gain / red trade-off bars).
 */
public final class TaczRefitScreen extends Screen {
    private static final String[] CAT_NAMES = {"瞄具", "枪口", "握把", "激光", "弹匣", "枪托"};
    private static final String[] CAT_PREFIX = {"s", "m", "g", "l", "e", "k"};
    private static final int[] CAT_COUNT = {7, 4, 4, 4, 4, 4};
    private static final String[] MODE_NAMES = {"全自动", "三连发", "半自动", "单发"};

    private static final String[][] NAMES = {
        {"机械瞄具", "红点镜", "全息镜", "2倍战术镜", "4倍 ELCAN", "1-6x LPVO", "4-8x 狙击镜"},
        {"原厂枪口", "骑士消音器", "三叉戟补偿", "旋风制退器"},
        {"无握把", "RK-0 垂直", "AFG 直角", "眼镜蛇握把"},
        {"无激光", "红光激光", "PEQ-15 绿光", "NGAL 激光"},
        {"标准弹匣", "一级扩容", "二级快扩", "三级弹鼓"},
        {"原厂枪托", "碳纤轻托", "CTR 战术托", "PSG 狙击托"}
    };

    private static final String[][] DESCS = {
        {"1.0x 开放机瞄", "1.1x 去光晕红点 · -16%散布", "1.25x 全息光环 · -22%散布", "双焦段 2x/1.25x · +6%射程", "双焦段 4x/1.25x · +12%射程", "三焦段 6x/3x/1.25x · +16%射程", "双焦段 8x/4x · +22%射程"},
        {"原厂枪口配置", "低噪消音 · 隐藏火光 · +5%射程", "-32% 垂直后坐 · -22%散布", "-28% 水平抖动 · +12%射程"},
        {"无前握把", "-28% 垂直后坐 · -22%开镜散布", "-26% 水平抖动 · -18%散布", "高机动控枪 · 减缓开镜减速"},
        {"无激光指示器", "3D红光激光 · -35%腰射散布", "3D绿光激光 · -45%腰射散布", "3D青光激光 · -50%腰射 · +5%爆头"},
        {"原厂弹容量", "弹容 +25% · 换弹 +5%", "弹容 +40% · 换弹 -20%", "弹容 +65% · 换弹 -10%"},
        {"原厂枪托", "开镜高机动 · -12%散布", "-24% 垂直/水平后坐 · -18%散布", "-34% 垂直/水平后坐 · +8%爆头"}
    };

    private static final String[][] ZOOM_LABELS = {
        {"1.0x"}, {"1.1x"}, {"1.25x"}, {"2x", "1.25x"}, {"4x", "1.25x"}, {"6x", "3x", "1.25x"}, {"8x", "4x"}
    };

    private FogPayloads.RefitPayload data;
    private int selectedCat = 0;

    private record Rect(int x, int y, int w, int h, Runnable onClick, int hoverCat, int hoverId) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<Rect> buttons = new ArrayList<>();

    public TaczRefitScreen(FogPayloads.RefitPayload data) {
        super(Component.literal("永恒工坊 · TACZ 6槽位改装台"));
        this.data = data;
    }

    public void updateData(FogPayloads.RefitPayload newData) {
        this.data = newData;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static void sendAct(byte kind, int cat, int id) {
        if (ClientPlayNetworking.canSend(FogPayloads.RefitActionPayload.TYPE)) {
            ClientPlayNetworking.send(new FogPayloads.RefitActionPayload(kind, (byte) cat, (byte) id));
        }
    }

    private static ItemStack modelIcon(String id) {
        ItemStack st = new ItemStack(Items.PAPER);
        st.set(DataComponents.ITEM_MODEL, Identifier.parse("fog:" + id));
        return st;
    }

    private static ItemStack liveGunStack(int gunId, int[] att) {
        ItemStack st = modelIcon("g" + gunId);
        st.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(
            List.of(), List.of(),
            List.of("s" + att[0], "m" + att[1], "g" + att[2], "l" + att[3], "e" + att[4], "k" + att[5]),
            List.of()
        ));
        return st;
    }

    // Mirror exact server stat formulas so hover preview matches server 100%
    private static int calcCap(int baseCap, int[] a) {
        return switch (a[4]) {
            case 1 -> Math.max(baseCap + 1, (int) Math.round(baseCap * 1.25));
            case 2 -> Math.max(baseCap + 2, (int) Math.round(baseCap * 1.40));
            case 3 -> Math.max(baseCap + 3, (int) Math.round(baseCap * 1.65));
            default -> baseCap;
        };
    }

    private static float calcLoadSec(int baseLoad, int[] a) {
        double ticks = switch (a[4]) {
            case 1 -> baseLoad * 1.05;
            case 2 -> Math.max(10, baseLoad * 0.80);
            case 3 -> Math.max(10, baseLoad * 0.90);
            default -> baseLoad;
        };
        return (float) (ticks / 20.0);
    }

    private static int calcRange(int baseRange, int[] a) {
        double m = 1.0 + switch (a[0]) { case 3 -> 0.06; case 4 -> 0.12; case 5 -> 0.16; case 6 -> 0.22; default -> 0.0; };
        if (a[1] == 1) m += 0.05;
        else if (a[1] == 3) m += 0.12;
        return (int) Math.round(baseRange * m);
    }

    private static float calcHead(int[] a) {
        return 1.55f + (a[3] == 3 ? 0.08f : 0f) + (a[5] == 3 ? 0.12f : 0f);
    }

    private static float calcRecoilPitch(int gunId, int[] a) {
        float base = gunId <= 3 ? 0.48f : gunId <= 7 ? 0.30f : gunId <= 10 ? 0.85f : gunId <= 12 ? 1.45f : gunId <= 15 ? 1.30f : gunId <= 17 ? 0.44f : 0.46f;
        float m = 1.0f;
        if (a[1] == 1) m *= 0.92f; else if (a[1] == 2) m *= 0.68f; else if (a[1] == 3) m *= 0.88f;
        if (a[2] == 1) m *= 0.72f; else if (a[2] == 3) m *= 0.88f;
        if (a[5] == 1) m *= 0.94f; else if (a[5] == 2) m *= 0.76f; else if (a[5] == 3) m *= 0.66f;
        return base * m * 0.78f;
    }

    private static float calcRecoilYaw(int gunId, int[] a) {
        float base = gunId <= 3 ? 0.16f : gunId <= 7 ? 0.18f : gunId <= 10 ? 0.15f : gunId <= 12 ? 0.18f : gunId <= 15 ? 0.24f : gunId <= 17 ? 0.20f : 0.14f;
        float m = 1.0f;
        if (a[1] == 1) m *= 0.92f; else if (a[1] == 3) m *= 0.72f;
        if (a[2] == 2) m *= 0.74f; else if (a[2] == 3) m *= 0.88f;
        if (a[5] == 2) m *= 0.76f; else if (a[5] == 3) m *= 0.66f;
        return base * m * 0.76f;
    }

    private static float calcAcc(int pellets, int delay, int[] a, boolean aim) {
        double base = pellets > 1 ? (aim ? 0.044 : 0.072) : aim ? (delay >= 7 ? 0.0007 : 0.0038) : 0.022;
        double m = 1.0;
        if (aim) {
            m *= switch (a[0]) { case 1 -> 0.84; case 2 -> 0.78; case 3 -> 0.70; case 4 -> 0.58; case 5 -> 0.50; case 6 -> 0.40; default -> 1.0; };
            if (a[2] == 1) m *= 0.78; else if (a[2] == 2) m *= 0.82; else if (a[2] == 3) m *= 0.85;
            if (a[3] == 1) m *= 0.88; else if (a[3] == 2) m *= 0.85; else if (a[3] == 3) m *= 0.78;
        } else {
            if (a[2] == 2) m *= 0.82; else if (a[2] == 3) m *= 0.85;
            if (a[3] == 1) m *= 0.65; else if (a[3] == 2) m *= 0.55; else if (a[3] == 3) m *= 0.50;
        }
        m *= switch (a[1]) { case 1 -> 0.85; case 2 -> 0.78; case 3 -> 0.84; default -> 1.0; };
        m *= switch (a[5]) { case 1 -> 0.88; case 2 -> 0.82; case 3 -> 0.76; default -> 1.0; };
        return (float) Math.max(5.0, Math.min(100.0, 100.0 - base * m * (aim ? 1800.0 : 900.0)));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor gfx, int mouseX, int mouseY, float partialTick) {
        if (data == null) return;
        buttons.clear();

        int sw = gfx.guiWidth();
        int sh = gfx.guiHeight();
        Font font = Minecraft.getInstance().font;

        int pw = Math.min(sw - 16, 420);
        int ph = Math.min(sh - 16, 242);
        int px = (sw - pw) / 2;
        int py = (sh - ph) / 2;

        // 1. Tactical Dark Blueprint Backdrop
        gfx.fill(0, 0, sw, sh, 0x88060A12);
        gfx.fill(px, py, px + pw, py + ph, 0xE60B111C);
        gfx.fill(px, py, px + pw, py + 2, 0xFF3BD8FF);
        gfx.fill(px, py + ph - 1, px + pw, py + ph, 0x553BD8FF);
        gfx.fill(px, py, px + 1, py + ph, 0x553BD8FF);
        gfx.fill(px + pw - 1, py, px + pw, py + ph, 0x553BD8FF);

        // Top Bar
        int ws = data.weaponSlot();
        int gunId = ws == 0 ? data.gun0() : data.gun1();
        String curName = ws == 0 ? data.name0() : data.name1();
        String curType = ws == 0 ? data.type0() : data.type1();
        String curAmmo = ws == 0 ? data.ammo0() : data.ammo1();

        gfx.text(font, "§3§l永恒工坊 §8│ §fTACZ 6槽位改装", px + 10, py + 8, 0xFFFFFFFF, true);

        // Weapon Switcher tabs (Primary / Secondary)
        int tabX = px + 150;
        drawBtn(gfx, font, mouseX, mouseY, tabX, py + 5, 72, 15, (ws == 0 ? "§b▶ " : "§7") + "主: " + data.name0(), ws == 0, () -> sendAct((byte) 1, 0, 0));
        drawBtn(gfx, font, mouseX, mouseY, tabX + 76, py + 5, 72, 15, (ws == 1 ? "§b▶ " : "§7") + "副: " + data.name1(), ws == 1, () -> sendAct((byte) 1, 0, 1));
        drawBtn(gfx, font, mouseX, mouseY, px + pw - 108, py + 5, 48, 15, "§e推荐", false, () -> sendAct((byte) 4, 0, 0));
        drawBtn(gfx, font, mouseX, mouseY, px + pw - 56, py + 5, 48, 15, "§c清空", false, () -> sendAct((byte) 5, 0, 0));

        // Layout split: Left Stage (64%) | Right TACZ Property Diagrams (36%)
        int leftW = pw - 152;
        int rightX = px + leftW + 6;
        int rightW = pw - leftW - 14;

        // 2. Left-Top: Live 3D Weapon Showcase Frame
        int stageY = py + 26;
        int stageH = 98;
        gfx.fill(px + 8, stageY, px + leftW, stageY + stageH, 0xAA0F1726);
        gfx.fill(px + 8, stageY, px + leftW, stageY + 1, 0x443BD8FF);
        gfx.text(font, "§b§l" + curName + "  §7" + curType + " · " + curAmmo, px + 14, stageY + 6, 0xFFFFFFFF, true);
        gfx.text(font, data.inMatch() ? "§e对局模式：磁石补给解锁" : "§a训练场：全配件免费试装", px + 14, stageY + 17, 0xFF9EB4C8, false);

        // Render giant live 3D gun item with current 6 attachments (updates live on hover too!)
        int[] hoverAtt = data.att().clone();
        int hoveredCat = -1, hoveredId = -1;

        // 3. 6 TACZ Attachment Category Nodes (horizontal strip below showcase)
        int catY = stageY + stageH + 6;
        int catW = (leftW - 18) / 6;
        for (int c = 0; c < 6; c++) {
            int cx = px + 8 + c * (catW + 2);
            boolean sel = (c == selectedCat);
            boolean hov = mouseX >= cx && mouseX < cx + catW && mouseY >= catY && mouseY < catY + 34;
            gfx.fill(cx, catY, cx + catW, catY + 34, sel ? 0xDD1A344D : hov ? 0xCC162436 : 0xAA0F1726);
            gfx.fill(cx, catY, cx + catW, catY + 2, sel ? 0xFF4BE8FF : 0x444B6580);
            gfx.item(modelIcon("att_" + CAT_PREFIX[c] + data.att()[c]), cx + (catW - 16) / 2, catY + 4);
            gfx.centeredText(font, (sel ? "§b" : "§7") + CAT_NAMES[c], cx + catW / 2, catY + 23, 0xFFFFFFFF);
            final int fc = c;
            buttons.add(new Rect(cx, catY, catW, 34, () -> selectedCat = fc, -1, -1));
        }

        // 4. Attachment Picker Strip for Selected Category
        int pickY = catY + 40;
        int count = CAT_COUNT[selectedCat];
        int slotW = Math.min(54, (leftW - 16) / count - 2);
        int optStartX = px + 8;
        String hoverTip = null;
        for (int id = 0; id < count; id++) {
            int sx = optStartX + id * (slotW + 2);
            boolean compat = (data.compatMasks()[selectedCat] & (1 << id)) != 0;
            boolean owned = (data.ownedMasks()[selectedCat] & (1 << id)) != 0;
            boolean equipped = data.att()[selectedCat] == id;
            boolean hov = mouseX >= sx && mouseX < sx + slotW && mouseY >= pickY && mouseY < pickY + 48;

            int bg = equipped ? 0xDD143D32 : !compat ? 0x992A1216 : !owned ? 0x99161A22 : hov ? 0xDD1F3448 : 0xBB111B2B;
            int border = equipped ? 0xFF44FF99 : !compat ? 0xAAFF4455 : hov ? 0xFF4BE8FF : 0x444B6580;
            gfx.fill(sx, pickY, sx + slotW, pickY + 48, bg);
            gfx.fill(sx, pickY, sx + slotW, pickY + 1, border);
            gfx.fill(sx, pickY + 47, sx + slotW, pickY + 48, border);

            gfx.item(modelIcon("att_" + CAT_PREFIX[selectedCat] + id), sx + (slotW - 16) / 2, pickY + 4);
            String label = NAMES[selectedCat][id];
            if (font.width(label) > slotW - 2) label = label.substring(0, Math.min(label.length(), 4));
            gfx.centeredText(font, (equipped ? "§a" : compat && owned ? "§f" : "§8") + label, sx + slotW / 2, pickY + 24, 0xFFFFFFFF);
            String stTag = equipped ? "§a✔已装" : !compat ? "§c不兼容" : !owned ? "§8🔒锁" : "§e安装";
            gfx.centeredText(font, stTag, sx + slotW / 2, pickY + 35, 0xFFFFFFFF);

            if (hov) {
                hoverTip = "§b" + NAMES[selectedCat][id] + " §8│ §f" + DESCS[selectedCat][id];
                if (compat && owned) {
                    hoveredCat = selectedCat;
                    hoveredId = id;
                    hoverAtt[selectedCat] = id;
                }
            }
            final int fc = selectedCat, fid = id;
            if (compat && owned) {
                buttons.add(new Rect(sx, pickY, slotW, 48, () -> sendAct((byte) 0, fc, fid), fc, fid));
            }
        }

        // Render the big 3D Gun Preview (with live hover attachment preview!)
        ItemStack bigGun = liveGunStack(gunId, hoverAtt);
        var pose = gfx.pose();
        pose.pushMatrix();
        float gunScale = 4.6f;
        float gx = px + 8 + (leftW - 8) / 2.0f - 8.0f * gunScale;
        float gy = stageY + 24 + (stageH - 28) / 2.0f - 8.0f * gunScale;
        pose.translate(gx, gy);
        pose.scale(gunScale, gunScale);
        gfx.item(bigGun, 0, 0);
        pose.popMatrix();

        // Quick Fire-Mode & Zoom buttons inside showcase bottom-right
        String fmStr = "火控: §e" + MODE_NAMES[Math.max(0, Math.min(3, data.fireMode()))];
        drawBtn(gfx, font, mouseX, mouseY, px + leftW - 76, stageY + stageH - 36, 70, 15, fmStr, false, () -> sendAct((byte) 2, 0, 0));
        int sc = data.att()[0];
        String zStr = "焦段: §b" + ZOOM_LABELS[sc][Math.floorMod(data.zoomIdx(), ZOOM_LABELS[sc].length)];
        drawBtn(gfx, font, mouseX, mouseY, px + leftW - 76, stageY + stageH - 18, 70, 15, zStr, false, () -> sendAct((byte) 3, 0, 0));

        // Bottom tip bar
        gfx.text(font, hoverTip != null ? hoverTip : "§7悬停配件可实时预览属性变化 · 按 §eZ §7或 §eESC §7关闭", px + 10, py + ph - 14, 0xFFAAC0D4, false);

        // 5. Right Panel: TACZ GunPropertyDiagrams (Base + Hover Delta Bars!)
        gfx.fill(rightX, stageY, rightX + rightW, py + ph - 20, 0xAA0F1726);
        gfx.fill(rightX, stageY, rightX + rightW, stageY + 1, 0x663BD8FF);
        gfx.text(font, hoveredId >= 0 ? "§e属性预览 (" + NAMES[hoveredCat][hoveredId] + ")" : "§b枪械属性面板", rightX + 6, stageY + 6, 0xFFFFFFFF, true);

        int[] curA = data.att();
        int curCap = calcCap(data.baseCap(), curA), simCap = calcCap(data.baseCap(), hoverAtt);
        float curLoad = calcLoadSec(data.baseLoad(), curA), simLoad = calcLoadSec(data.baseLoad(), hoverAtt);
        int curRng = calcRange(data.baseRange(), curA), simRng = calcRange(data.baseRange(), hoverAtt);
        float curHead = calcHead(curA), simHead = calcHead(hoverAtt);
        float curAds = calcAcc(data.pellets(), data.baseDelay(), curA, true), simAds = calcAcc(data.pellets(), data.baseDelay(), hoverAtt, true);
        float curHip = calcAcc(data.pellets(), data.baseDelay(), curA, false), simHip = calcAcc(data.pellets(), data.baseDelay(), hoverAtt, false);
        float curRP = calcRecoilPitch(gunId, curA), simRP = calcRecoilPitch(gunId, hoverAtt);
        float curRY = calcRecoilYaw(gunId, curA), simRY = calcRecoilYaw(gunId, hoverAtt);

        int by = stageY + 21;
        int rowStep = 19;
        drawDiagram(gfx, font, rightX + 6, by, rightW - 12, "伤害", data.baseDmg() * data.pellets(), data.baseDmg() * data.pellets(), 120f, false,
            data.baseDmg() + (data.pellets() > 1 ? "×" + data.pellets() : ""));
        drawDiagram(gfx, font, rightX + 6, by + rowStep, rightW - 12, "爆头", curHead, simHead, 2.0f, false, String.format("%.2fx", simHead));
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 2, rightW - 12, "射程", curRng, simRng, 160f, false, simRng + "m");
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 3, rightW - 12, "弹容", curCap, simCap, 100f, false, String.valueOf(simCap));
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 4, rightW - 12, "换弹", curLoad, simLoad, 4.5f, true, String.format("%.1fs", simLoad));
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 5, rightW - 12, "开镜精度", curAds, simAds, 100f, false, Math.round(simAds) + "%");
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 6, rightW - 12, "腰射精度", curHip, simHip, 100f, false, Math.round(simHip) + "%");
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 7, rightW - 12, "垂直后坐", curRP, simRP, 1.6f, true, String.format("%.2f°", simRP));
        drawDiagram(gfx, font, rightX + 6, by + rowStep * 8, rightW - 12, "水平抖动", curRY, simRY, 0.35f, true, String.format("%.2f°", simRY));
    }

    private void drawBtn(GuiGraphicsExtractor gfx, Font font, int mx, int my, int x, int y, int w, int h, String label, boolean active, Runnable action) {
        boolean hov = mx >= x && mx < x + w && my >= y && my < y + h;
        gfx.fill(x, y, x + w, y + h, active ? 0xDD1A3B54 : hov ? 0xDD22354A : 0xBB141E2E);
        gfx.fill(x, y, x + w, y + 1, active || hov ? 0xFF4BE8FF : 0x444A647E);
        gfx.centeredText(font, label, x + w / 2, y + (h - 8) / 2, 0xFFFFFFFF);
        buttons.add(new Rect(x, y, w, h, action, -1, -1));
    }

    private void drawDiagram(GuiGraphicsExtractor gfx, Font font, int x, int y, int w, String label, float cur, float sim, float maxVal, boolean lowerIsBetter, String valText) {
        float delta = sim - cur;
        boolean better = lowerIsBetter ? (delta < -0.005f) : (delta > 0.005f);
        boolean worse = lowerIsBetter ? (delta > 0.005f) : (delta < -0.005f);
        int valCol = better ? 0xFF55FF99 : worse ? 0xFFFF6666 : 0xFFE6F2FF;

        gfx.text(font, label, x, y, 0xFF9EB4C8, false);
        gfx.text(font, valText, x + w - font.width(valText), y, valCol, false);

        int barY = y + 10;
        int barH = 4;
        gfx.fill(x, barY, x + w, barY + barH, 0xFF1A2434);

        int curW = Math.max(1, Math.min(w, Math.round(w * Math.min(1f, cur / maxVal))));
        int simW = Math.max(1, Math.min(w, Math.round(w * Math.min(1f, sim / maxVal))));
        int baseW = Math.min(curW, simW);
        gfx.fill(x, barY, x + baseW, barY + barH, 0xFF5FA8D3);
        if (simW > curW) {
            gfx.fill(x + curW, barY, x + simW, barY + barH, lowerIsBetter ? 0xFFFF5566 : 0xFF44FF88);
        } else if (simW < curW) {
            gfx.fill(x + simW, barY, x + curW, barY + barH, lowerIsBetter ? 0xFF44FF88 : 0xFFFF5566);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            for (Rect r : buttons) {
                if (r.contains(event.x(), event.y())) {
                    Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    r.onClick.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isEscape() || event.key() == InputConstants.KEY_Z || event.key() == InputConstants.KEY_E) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }
}
