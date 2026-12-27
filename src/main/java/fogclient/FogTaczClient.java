package fogclient;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class FogTaczClient implements ClientModInitializer {
    private static final KeyMapping.Category CATEGORY =
        KeyMapping.Category.register(Identifier.parse("fogport_tacz_client:keys"));

    private static KeyMapping keyReload;
    private static KeyMapping keyZoom;
    private static KeyMapping keyFireMode;
    private static KeyMapping keyRefit;
    private static KeyMapping keyInspect;
    private static KeyMapping keyAdsMode;
    private static KeyMapping keyWorldMap;

    private static boolean wasHoldingLeft = false;
    private static boolean wasHoldingRight = false;

    private static void sendKey(byte action) {
        if (ClientPlayNetworking.canSend(FogPayloads.KeyPayload.TYPE)) {
            ClientPlayNetworking.send(new FogPayloads.KeyPayload(action));
        }
    }

    @Override
    public void onInitializeClient() {
        PayloadTypeRegistry.serverboundPlay().register(FogPayloads.KeyPayload.TYPE, FogPayloads.KeyPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FogPayloads.HudPayload.TYPE, FogPayloads.HudPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FogPayloads.RefitPayload.TYPE, FogPayloads.RefitPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(FogPayloads.RefitActionPayload.TYPE, FogPayloads.RefitActionPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FogPayloads.DmgDirPayload.TYPE, FogPayloads.DmgDirPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FogPayloads.VitalsPayload.TYPE, FogPayloads.VitalsPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FogPayloads.MapInitPayload.TYPE, FogPayloads.MapInitPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(FogPayloads.MapStatePayload.TYPE, FogPayloads.MapStatePayload.CODEC);

        ClientPlayNetworking.registerGlobalReceiver(FogPayloads.MapInitPayload.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> TaczMapData.applyInit(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(FogPayloads.MapStatePayload.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> TaczMapData.applyState(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(FogPayloads.DmgDirPayload.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> {
                TaczState.active = true;
                TaczState.dmgAngleDeg = payload.relAngleDeg();
                TaczState.dmgIntensity = Math.max(0.25f, Math.min(1.0f, payload.intensity()));
                TaczState.dmgTimer = 1.65f;
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(FogPayloads.VitalsPayload.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> {
                TaczState.active = true;
                TaczState.hp = Math.max(0, payload.hp());
                TaczState.maxHp = Math.max(1, payload.maxHp());
                TaczState.shield = Math.max(0, payload.shield());
                TaczState.armorPct = Math.max(0, Math.min(60, payload.armorPct()));
            });
        });

        ClientPlayNetworking.registerGlobalReceiver(FogPayloads.HudPayload.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> TaczState.applyHud(payload));
        });

        ClientPlayNetworking.registerGlobalReceiver(FogPayloads.RefitPayload.TYPE, (payload, ctx) -> {
            ctx.client().execute(() -> {
                TaczState.latestRefit = payload;
                Minecraft mc = ctx.client();
                if (mc.gui.screen() instanceof TaczRefitScreen refit) {
                    refit.updateData(payload);
                } else {
                    mc.gui.setScreen(new TaczRefitScreen(payload));
                }
            });
        });

        keyReload = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.reload", InputConstants.KEY_R, CATEGORY));
        keyZoom = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.zoom", InputConstants.KEY_N, CATEGORY));
        keyFireMode = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.fire_mode", InputConstants.KEY_B, CATEGORY));
        keyRefit = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.refit", InputConstants.KEY_Z, CATEGORY));
        keyInspect = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.inspect", InputConstants.KEY_V, CATEGORY));
        keyAdsMode = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.ads_mode", InputConstants.KEY_H, CATEGORY));
        keyWorldMap = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.fogclient.world_map", InputConstants.KEY_M, CATEGORY));

        HudElementRegistry.addLast(Identifier.parse("fogport_tacz_client:tacz_hud"), TaczHudRenderer::render);
        HudElementRegistry.addLast(Identifier.parse("fogport_tacz_client:minimap"), TaczMinimapRenderer::render);
        HudElementRegistry.replaceElement(VanillaHudElements.HEALTH_BAR, orig -> (gfx, delta) -> {
            if (TaczState.active) {
                TaczHudRenderer.renderHealthBar(gfx);
            } else {
                orig.extractRenderState(gfx, delta);
            }
        });
        HudElementRegistry.replaceElement(VanillaHudElements.ARMOR_BAR, orig -> (gfx, delta) -> {
            if (!TaczState.active) orig.extractRenderState(gfx, delta);
        });
        HudElementRegistry.replaceElement(VanillaHudElements.FOOD_BAR, orig -> (gfx, delta) -> {
            if (!TaczState.active) orig.extractRenderState(gfx, delta);
        });

        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
            TaczState.reset();
            TaczMapData.resetSession();
            wasHoldingLeft = false;
            wasHoldingRight = false;
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            TaczState.reset();
            TaczMapData.resetSession();
            wasHoldingLeft = false;
            wasHoldingRight = false;
        });

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    private void onTick(Minecraft mc) {
        if (mc.player == null || mc.getConnection() == null) return;
        if (!ClientPlayNetworking.canSend(FogPayloads.KeyPayload.TYPE)) {
            if (TaczState.active) TaczState.reset();
            return;
        }

        if (!TaczState.handshakeSent) {
            TaczState.handshakeSent = true;
            sendKey(FogPayloads.KEY_HELLO);
        }

        // Tick client-side 3D Laser Sight beam & dot + Xaero-style chunk terrain sampler
        TaczEffects.tickLaser(mc);
        TaczMapData.tickChunkScan(mc);

        boolean inGameplay = mc.gui.screen() == null;

        while (keyWorldMap.consumeClick()) {
            if (inGameplay && TaczState.active && TaczMapData.hasMap()) {
                mc.gui.setScreen(new TaczWorldMapScreen());
            } else if (mc.gui.screen() instanceof TaczWorldMapScreen) {
                mc.gui.setScreen(null);
            }
        }

        while (keyReload.consumeClick()) {
            if (inGameplay) sendKey(FogPayloads.KEY_RELOAD);
        }
        while (keyZoom.consumeClick()) {
            if (inGameplay) sendKey(FogPayloads.KEY_ZOOM);
        }
        while (keyFireMode.consumeClick()) {
            if (inGameplay) sendKey(FogPayloads.KEY_FIRE_MODE);
        }
        while (keyRefit.consumeClick()) {
            if (inGameplay) sendKey(FogPayloads.KEY_REFIT);
        }
        while (keyInspect.consumeClick()) {
            if (inGameplay) TaczState.startInspect();
        }
        while (keyAdsMode.consumeClick()) {
            if (inGameplay) {
                TaczState.holdAdsMode = !TaczState.holdAdsMode;
                mc.player.sendOverlayMessage(Component.literal(
                    "§3雾港 TACZ §8│ §f开镜方式已切换为：" + (TaczState.holdAdsMode ? "§e按住右键开镜" : "§b点按右键开镜")
                ));
            }
        }

        boolean canAuto = inGameplay && TaczState.holdingGun && TaczState.fireMode == 0 && !TaczState.reloading;
        boolean leftDown = canAuto && mc.mouseHandler.isLeftPressed();
        if (leftDown && !wasHoldingLeft) {
            wasHoldingLeft = true;
            sendKey(FogPayloads.KEY_HOLD_FIRE_ON);
        } else if (!leftDown && wasHoldingLeft) {
            wasHoldingLeft = false;
            sendKey(FogPayloads.KEY_HOLD_FIRE_OFF);
        }

        if (TaczState.holdAdsMode) {
            boolean canAds = inGameplay && TaczState.holdingGun && !TaczState.reloading;
            boolean rightDown = canAds && mc.mouseHandler.isRightPressed();
            if (rightDown && !wasHoldingRight) {
                wasHoldingRight = true;
                sendKey(FogPayloads.KEY_HOLD_ADS_ON);
            } else if (!rightDown && wasHoldingRight) {
                wasHoldingRight = false;
                sendKey(FogPayloads.KEY_HOLD_ADS_OFF);
            }
        } else if (wasHoldingRight) {
            wasHoldingRight = false;
        }
    }
}
