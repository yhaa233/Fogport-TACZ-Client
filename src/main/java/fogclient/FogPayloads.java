package fogclient;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public final class FogPayloads {
    public static final byte KEY_RELOAD = 0;
    public static final byte KEY_ZOOM = 1;
    public static final byte KEY_FIRE_MODE = 2;
    public static final byte KEY_REFIT = 3;
    public static final byte KEY_HOLD_FIRE_ON = 4;
    public static final byte KEY_HOLD_FIRE_OFF = 5;
    public static final byte KEY_HELLO = 6;
    public static final byte KEY_HOLD_ADS_ON = 7;
    public static final byte KEY_HOLD_ADS_OFF = 8;

    public record KeyPayload(byte action) implements CustomPacketPayload {
        public static final Type<KeyPayload> TYPE = new Type<>(Identifier.parse("fog:key"));
        public static final StreamCodec<FriendlyByteBuf, KeyPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BYTE, KeyPayload::action, KeyPayload::new
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record HudPayload(
        int flags,
        int mag,
        int maxMag,
        int reserve,
        byte fireMode,
        byte scopeId,
        byte zoomStages,
        byte laserColor,
        byte gunClass,
        float targetZoom,
        float reloadProgress,
        float recoilPitch,
        float recoilYaw,
        byte hitEvent,
        String gunName,
        String zoomLabel,
        String ammoName
    ) implements CustomPacketPayload {
        public static final Type<HudPayload> TYPE = new Type<>(Identifier.parse("fog:hud"));
        public static final StreamCodec<FriendlyByteBuf, HudPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeVarInt(v.flags);
                buf.writeVarInt(v.mag);
                buf.writeVarInt(v.maxMag);
                buf.writeVarInt(v.reserve);
                buf.writeByte(v.fireMode);
                buf.writeByte(v.scopeId);
                buf.writeByte(v.zoomStages);
                buf.writeByte(v.laserColor);
                buf.writeByte(v.gunClass);
                buf.writeFloat(v.targetZoom);
                buf.writeFloat(v.reloadProgress);
                buf.writeFloat(v.recoilPitch);
                buf.writeFloat(v.recoilYaw);
                buf.writeByte(v.hitEvent);
                buf.writeUtf(v.gunName, 64);
                buf.writeUtf(v.zoomLabel, 16);
                buf.writeUtf(v.ammoName, 16);
            },
            buf -> new HudPayload(
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readByte(),
                buf.readUtf(64), buf.readUtf(16), buf.readUtf(16)
            )
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RefitPayload(
        byte weaponSlot, boolean inMatch,
        int gun0, int gun1,
        String name0, String name1, String type0, String type1, String ammo0, String ammo1,
        int baseDmg, int pellets, int baseCap, int baseLoad, int baseRange, int baseDelay,
        int[] att, int[] compatMasks, int[] ownedMasks,
        byte fireMode, byte allowedModes, byte zoomIdx
    ) implements CustomPacketPayload {
        public static final Type<RefitPayload> TYPE = new Type<>(Identifier.parse("fog:refit"));
        public static final StreamCodec<FriendlyByteBuf, RefitPayload> CODEC = StreamCodec.of(
            (buf, v) -> {
                buf.writeByte(v.weaponSlot); buf.writeBoolean(v.inMatch);
                buf.writeVarInt(v.gun0); buf.writeVarInt(v.gun1);
                buf.writeUtf(v.name0, 48); buf.writeUtf(v.name1, 48);
                buf.writeUtf(v.type0, 24); buf.writeUtf(v.type1, 24);
                buf.writeUtf(v.ammo0, 16); buf.writeUtf(v.ammo1, 16);
                buf.writeVarInt(v.baseDmg); buf.writeVarInt(v.pellets); buf.writeVarInt(v.baseCap);
                buf.writeVarInt(v.baseLoad); buf.writeVarInt(v.baseRange); buf.writeVarInt(v.baseDelay);
                for (int i = 0; i < 6; i++) buf.writeByte(v.att[i]);
                for (int i = 0; i < 6; i++) buf.writeVarInt(v.compatMasks[i]);
                for (int i = 0; i < 6; i++) buf.writeVarInt(v.ownedMasks[i]);
                buf.writeByte(v.fireMode); buf.writeByte(v.allowedModes); buf.writeByte(v.zoomIdx);
            },
            buf -> {
                byte ws = buf.readByte(); boolean im = buf.readBoolean();
                int g0 = buf.readVarInt(), g1 = buf.readVarInt();
                String n0 = buf.readUtf(48), n1 = buf.readUtf(48), t0 = buf.readUtf(24), t1 = buf.readUtf(24), a0 = buf.readUtf(16), a1 = buf.readUtf(16);
                int bd = buf.readVarInt(), pl = buf.readVarInt(), bc = buf.readVarInt(), bl = buf.readVarInt(), br = buf.readVarInt(), bdl = buf.readVarInt();
                int[] at = new int[6], cm = new int[6], om = new int[6];
                for (int i = 0; i < 6; i++) at[i] = buf.readByte();
                for (int i = 0; i < 6; i++) cm[i] = buf.readVarInt();
                for (int i = 0; i < 6; i++) om[i] = buf.readVarInt();
                return new RefitPayload(ws, im, g0, g1, n0, n1, t0, t1, a0, a1, bd, pl, bc, bl, br, bdl, at, cm, om, buf.readByte(), buf.readByte(), buf.readByte());
            }
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record RefitActionPayload(byte kind, byte cat, byte id) implements CustomPacketPayload {
        public static final Type<RefitActionPayload> TYPE = new Type<>(Identifier.parse("fog:refit_act"));
        public static final StreamCodec<FriendlyByteBuf, RefitActionPayload> CODEC = StreamCodec.of(
            (buf, v) -> { buf.writeByte(v.kind); buf.writeByte(v.cat); buf.writeByte(v.id); },
            buf -> new RefitActionPayload(buf.readByte(), buf.readByte(), buf.readByte())
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record DmgDirPayload(float relAngleDeg, float intensity) implements CustomPacketPayload {
        public static final Type<DmgDirPayload> TYPE = new Type<>(Identifier.parse("fog:dmg_dir"));
        public static final StreamCodec<FriendlyByteBuf, DmgDirPayload> CODEC = StreamCodec.of(
            (buf, v) -> { buf.writeFloat(v.relAngleDeg); buf.writeFloat(v.intensity); },
            buf -> new DmgDirPayload(buf.readFloat(), buf.readFloat())
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record VitalsPayload(int hp, int maxHp, int shield, int armorPct) implements CustomPacketPayload {
        public static final Type<VitalsPayload> TYPE = new Type<>(Identifier.parse("fog:vitals"));
        public static final StreamCodec<FriendlyByteBuf, VitalsPayload> CODEC = StreamCodec.of(
            (buf, v) -> { buf.writeVarInt(v.hp); buf.writeVarInt(v.maxHp); buf.writeVarInt(v.shield); buf.writeVarInt(v.armorPct); },
            buf -> new VitalsPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt())
        );
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
}
