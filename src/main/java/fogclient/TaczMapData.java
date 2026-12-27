package fogclient;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.zip.Inflater;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Xaero-inspired per-fingerprint terrain & zone map engine for Fogport.
 * Strictly isolates terrain caches by server map fingerprint (6 battlefields + training range)
 * so cross-map tile mixing ("串图") is impossible.
 */
public final class TaczMapData {
    public static final int TEX_SIZE = 400;   // Terrain DynamicTexture (400x400: 2 blk/px for 800x800, 1 blk/px for 160x160)
    public static final int ZONE_SIZE = 200;  // Zone overlay DynamicTexture (200x200)

    public static final Identifier TERRAIN_TEX_ID = Identifier.parse("fogport_tacz_client:map_terrain");
    public static final Identifier ZONE_TEX_ID = Identifier.parse("fogport_tacz_client:map_zone");

    public static final class MapCache {
        public final int mapId;
        public final int fingerprint;
        public final int ox;
        public final int oz;
        public final int span;
        public final int activeSize; // 400 for 800-span battlefields, 160 for 160-span training range
        public final boolean isTeam;
        public final String mapName;
        public final String mapTag;
        public final int[] pixels;
        public final Set<Long> sampledChunks = new HashSet<>();

        MapCache(int mapId, int fingerprint, int ox, int oz, int span, boolean isTeam, String mapName, String mapTag) {
            this.mapId = mapId;
            this.fingerprint = fingerprint;
            this.ox = ox;
            this.oz = oz;
            this.span = Math.max(64, span);
            this.activeSize = this.span >= 400 ? TEX_SIZE : Math.min(TEX_SIZE, this.span);
            this.isTeam = isTeam;
            this.mapName = mapName;
            this.mapTag = mapTag;
            this.pixels = new int[this.activeSize * this.activeSize];
            Arrays.fill(this.pixels, 0xFF101822);
        }
    }

    // Strictly isolated map caches keyed by fingerprint
    private static final Map<Integer, MapCache> CACHES = new HashMap<>();
    private static MapCache activeCache = null;

    private static DynamicTexture terrainTex = null;
    private static DynamicTexture zoneTex = null;
    private static boolean texturesRegistered = false;

    // Live tactical telemetry (valid only when stateFingerprint == activeCache.fingerprint)
    public static boolean hasZone = false;
    public static int stateFingerprint = 0;
    public static int phase = 0;
    public static boolean moving = false;
    public static boolean lastPhase = false;
    public static int leftSec = 0;
    public static float curX, curZ, curR = 566f;
    public static float nextX, nextZ, nextR = 275f;
    public static int selfTeam = 0;
    public static List<FogPayloads.MateInfo> mates = List.of();
    public static List<FogPayloads.DropInfo> drops = List.of();
    public static List<FogPayloads.PingInfo> pings = List.of();
    public static long lastStateNanos = 0L;

    private static int scanTickCounter = 0;

    private static void ensureTextures() {
        if (texturesRegistered) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getTextureManager() == null) return;
        terrainTex = new DynamicTexture("fogport_map_terrain", TEX_SIZE, TEX_SIZE, false);
        zoneTex = new DynamicTexture("fogport_map_zone", ZONE_SIZE, ZONE_SIZE, false);
        clearImage(terrainTex.getPixels(), 0xFF101822);
        clearImage(zoneTex.getPixels(), 0x00000000);
        terrainTex.upload();
        zoneTex.upload();
        mc.getTextureManager().register(TERRAIN_TEX_ID, terrainTex);
        mc.getTextureManager().register(ZONE_TEX_ID, zoneTex);
        texturesRegistered = true;
    }

    private static void clearImage(NativeImage img, int argb) {
        if (img == null) return;
        int w = img.getWidth(), h = img.getHeight();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                img.setPixel(x, y, argb);
            }
        }
    }

    public static void resetSession() {
        activeCache = null;
        hasZone = false;
        stateFingerprint = 0;
        mates = List.of();
        drops = List.of();
        pings = List.of();
        lastStateNanos = 0L;
        if (zoneTex != null && zoneTex.getPixels() != null) {
            clearImage(zoneTex.getPixels(), 0x00000000);
            zoneTex.upload();
        }
    }

    public static boolean hasMap() {
        return activeCache != null && texturesRegistered;
    }

    public static MapCache current() {
        return activeCache;
    }

    public static float uvSpanRatio() {
        return activeCache == null ? 1.0f : (activeCache.activeSize / (float) TEX_SIZE);
    }

    public static float worldToU(double wx) {
        if (activeCache == null) return 0.5f;
        double norm = (wx - (activeCache.ox - activeCache.span * 0.5)) / activeCache.span;
        return (float) (norm * uvSpanRatio());
    }

    public static float worldToV(double wz) {
        if (activeCache == null) return 0.5f;
        double norm = (wz - (activeCache.oz - activeCache.span * 0.5)) / activeCache.span;
        return (float) (norm * uvSpanRatio());
    }

    public static float worldToZoneU(double wx) {
        if (activeCache == null) return 0.5f;
        return (float) ((wx - (activeCache.ox - activeCache.span * 0.5)) / activeCache.span);
    }

    public static float worldToZoneV(double wz) {
        if (activeCache == null) return 0.5f;
        return (float) ((wz - (activeCache.oz - activeCache.span * 0.5)) / activeCache.span);
    }

    public static float secondsSinceLastState() {
        if (lastStateNanos == 0L) return 0f;
        return Math.max(0f, Math.min(5.5f, (System.nanoTime() - lastStateNanos) / 1_000_000_000.0f));
    }

    public static boolean isOutsideCurrentZone(double wx, double wz) {
        if (!hasZone) return false;
        return Math.hypot(wx - curX, wz - curZ) > curR;
    }

    public static boolean isInsideNextZone(double wx, double wz) {
        if (!hasZone) return false;
        return Math.hypot(wx - nextX, wz - nextZ) <= nextR;
    }

    public static int distToNextZone(double wx, double wz) {
        if (!hasZone) return 0;
        return Math.max(0, (int) Math.ceil(Math.hypot(wx - nextX, wz - nextZ) - nextR));
    }

    public static void applyInit(FogPayloads.MapInitPayload pkt) {
        TaczState.active = true;
        ensureTextures();

        int fp = pkt.fingerprint();
        boolean isNew = !CACHES.containsKey(fp);
        MapCache cache = CACHES.computeIfAbsent(fp, k -> new MapCache(
            pkt.mapId(), fp, pkt.ox(), pkt.oz(), pkt.span(), pkt.isTeam(), pkt.mapName(), pkt.mapTag()
        ));

        if (isNew && pkt.gridSize() > 0 && pkt.paletteZlib().length > 0) {
            byte[] pal = inflate(pkt.paletteZlib(), pkt.gridSize() * pkt.gridSize());
            if (pal != null) {
                int gs = pkt.gridSize();
                int as = cache.activeSize;
                for (int y = 0; y < as; y++) {
                    int sy = Math.min(gs - 1, (y * gs) / as);
                    int srcRow = sy * gs;
                    int dstRow = y * as;
                    for (int x = 0; x < as; x++) {
                        int sx = Math.min(gs - 1, (x * gs) / as);
                        int packed = pal[srcRow + sx] & 0xFF;
                        int argb = MapColor.getColorFromPackedId(packed);
                        if ((argb & 0xFF000000) == 0) argb = 0xFF141C26;
                        cache.pixels[dstRow + x] = argb;
                    }
                }
            }
        }

        activeCache = cache;
        // Clear zone overlay & live markers immediately on map switch (zero cross-map leakage)
        hasZone = false;
        stateFingerprint = 0;
        mates = List.of();
        drops = List.of();
        pings = List.of();
        lastStateNanos = 0L;

        if (terrainTex != null && terrainTex.getPixels() != null) {
            NativeImage img = terrainTex.getPixels();
            clearImage(img, 0xFF101822);
            int as = cache.activeSize;
            for (int y = 0; y < as; y++) {
                int row = y * as;
                for (int x = 0; x < as; x++) {
                    img.setPixel(x, y, cache.pixels[row + x]);
                }
            }
            terrainTex.upload();
        }
        if (zoneTex != null && zoneTex.getPixels() != null) {
            clearImage(zoneTex.getPixels(), 0x00000000);
            zoneTex.upload();
        }
    }

    public static void applyState(FogPayloads.MapStatePayload pkt) {
        if (activeCache == null || pkt.fingerprint() != activeCache.fingerprint) return;
        TaczState.active = true;
        ensureTextures();

        hasZone = true;
        stateFingerprint = pkt.fingerprint();
        phase = pkt.phase();
        moving = pkt.moving();
        lastPhase = pkt.last();
        leftSec = pkt.leftSec();
        curX = pkt.curX();
        curZ = pkt.curZ();
        curR = pkt.curR();
        nextX = pkt.nextX();
        nextZ = pkt.nextZ();
        nextR = pkt.nextR();
        selfTeam = pkt.selfTeam();
        mates = pkt.mates();
        drops = pkt.drops();
        pings = pkt.pings();
        lastStateNanos = System.nanoTime();

        rebuildZoneTexture();
    }

    private static void rebuildZoneTexture() {
        if (zoneTex == null || zoneTex.getPixels() == null || activeCache == null) return;
        NativeImage img = zoneTex.getPixels();
        int ox = activeCache.ox;
        int oz = activeCache.oz;
        float span = activeCache.span;
        float minX = ox - span * 0.5f;
        float minZ = oz - span * 0.5f;
        float step = span / ZONE_SIZE;

        float curRingThick = Math.max(2.2f, step * 0.72f);
        float nextRingThick = Math.max(2.0f, step * 0.65f);
        boolean showNextFill = curR > nextR + 2.0f;

        for (int j = 0; j < ZONE_SIZE; j++) {
            float wz = minZ + (j + 0.5f) * step;
            float dzCur = wz - curZ;
            float dzNext = wz - nextZ;
            for (int i = 0; i < ZONE_SIZE; i++) {
                float wx = minX + (i + 0.5f) * step;
                float dCur = (float) Math.hypot(wx - curX, dzCur) - curR;
                float dNext = (float) Math.hypot(wx - nextX, dzNext) - nextR;

                int col = 0x00000000;
                if (Math.abs(dNext) <= nextRingThick) {
                    // Crisp white ring for the Next Safe Zone (新的安全区)
                    col = 0xFAFFFFFF;
                } else if (Math.abs(dCur) <= curRingThick) {
                    // Glowing cyan-blue ring for Current Zone Boundary
                    col = 0xF52AE6FF;
                } else if (dCur > 0f) {
                    // Toxic / Poison Zone coverage: translucent purple-violet fog + subtle diagonal hazard stripes
                    boolean stripe = ((i + j) % 6) == 0;
                    col = stripe ? 0xA88A24C2 : 0x7A581682;
                } else if (showNextFill && dNext <= 0f) {
                    // Subtle emerald-white sheen inside the Next Safe Zone
                    col = 0x1838FFAA;
                }
                img.setPixel(i, j, col);
            }
        }
        zoneTex.upload();
    }

    /**
     * Xaero-style live client chunk terrain sampler:
     * Upgrades loaded chunks around the player with real-time 1:1 / 2:1 hillshaded block colors,
     * stored strictly inside activeCache (keyed by fingerprint -> zero cross-map leakage).
     */
    public static void tickChunkScan(Minecraft mc) {
        if (!TaczState.active || activeCache == null || !texturesRegistered) return;
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) return;
        NativeImage img = terrainTex != null ? terrainTex.getPixels() : null;
        if (img == null) return;

        scanTickCounter++;
        int pChunkX = mc.player.chunkPosition().x();
        int pChunkZ = mc.player.chunkPosition().z();
        int radius = activeCache.mapId == 0 ? 4 : 5;
        int minX = activeCache.ox - activeCache.span / 2;
        int maxX = activeCache.ox + activeCache.span / 2;
        int minZ = activeCache.oz - activeCache.span / 2;
        int maxZ = activeCache.oz + activeCache.span / 2;
        int step = activeCache.span / activeCache.activeSize; // 2 for 800-span, 1 for 160-span
        int as = activeCache.activeSize;

        int budget = 3;
        boolean dirty = false;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        // Periodically refresh player's current chunk so live block/airdrop changes appear
        if (scanTickCounter % 40 == 0) {
            long selfKey = (((long) pChunkX) << 32) ^ (pChunkZ & 0xFFFFFFFFL);
            activeCache.sampledChunks.remove(selfKey);
        }

        outer:
        for (int r = 0; r <= radius; r++) {
            for (int dcx = -r; dcx <= r; dcx++) {
                for (int dcz = -r; dcz <= r; dcz++) {
                    if (Math.max(Math.abs(dcx), Math.abs(dcz)) != r) continue;
                    int cx = pChunkX + dcx;
                    int cz = pChunkZ + dcz;
                    long key = (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
                    if (activeCache.sampledChunks.contains(key)) continue;

                    int wx0 = cx << 4;
                    int wz0 = cz << 4;
                    if (wx0 + 16 <= minX || wx0 >= maxX || wz0 + 16 <= minZ || wz0 >= maxZ) {
                        activeCache.sampledChunks.add(key);
                        continue;
                    }

                    LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;

                    activeCache.sampledChunks.add(key);
                    for (int lz = 0; lz < 16; lz += step) {
                        int wz = wz0 + lz;
                        if (wz < minZ || wz >= maxZ) continue;
                        int py = (wz - minZ) / step;
                        if (py < 0 || py >= as) continue;

                        for (int lx = 0; lx < 16; lx += step) {
                            int wx = wx0 + lx;
                            if (wx < minX || wx >= maxX) continue;
                            int px = (wx - minX) / step;
                            if (px < 0 || px >= as) continue;

                            int argb = sampleWorldPixel(level, chunk, wx, wz, lx, lz, pos);
                            if (argb != 0) {
                                activeCache.pixels[py * as + px] = argb;
                                img.setPixel(px, py, argb);
                                dirty = true;
                            }
                        }
                    }

                    budget--;
                    if (budget <= 0) break outer;
                }
            }
        }

        if (dirty) {
            terrainTex.upload();
        }
    }

    private static int sampleWorldPixel(ClientLevel level, LevelChunk chunk, int wx, int wz, int lx, int lz, BlockPos.MutableBlockPos pos) {
        int topY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz);
        int minBuild = level.getMinY();
        if (topY <= minBuild) return 0;

        int foundY = topY;
        MapColor mc = MapColor.NONE;
        for (int y = topY; y >= Math.max(minBuild, topY - 12); y--) {
            pos.set(wx, y, wz);
            BlockState st = chunk.getBlockState(pos);
            if (st.isAir()) continue;
            MapColor c = st.getMapColor(level, pos);
            if (c != MapColor.NONE) {
                mc = c;
                foundY = y;
                break;
            }
        }
        if (mc == MapColor.NONE) return 0;

        // Xaero-style north-south elevation hillshading
        int northY = foundY;
        if (lz > 0) {
            northY = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz - 1);
        } else {
            pos.set(wx, foundY, wz - 1);
            northY = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz - 1);
        }
        MapColor.Brightness bright = foundY > northY ? MapColor.Brightness.HIGH
            : foundY < northY ? MapColor.Brightness.LOW
            : MapColor.Brightness.NORMAL;
        return mc.calculateARGBColor(bright);
    }

    private static byte[] inflate(byte[] compressed, int expectedLen) {
        try {
            Inflater inf = new Inflater();
            inf.setInput(compressed);
            ByteArrayOutputStream out = new ByteArrayOutputStream(expectedLen);
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n <= 0) break;
                out.write(buf, 0, n);
            }
            inf.end();
            byte[] res = out.toByteArray();
            return res.length >= expectedLen ? res : null;
        } catch (Exception e) {
            return null;
        }
    }
}
