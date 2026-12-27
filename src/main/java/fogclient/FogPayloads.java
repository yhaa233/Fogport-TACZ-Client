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

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record HudPayload(
        int flags,
        int mag,
        int maxMag,
        int reserve,
        byte fireMode,
        byte scopeId,
        byte zoomStages,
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
                buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readByte(),
                buf.readUtf(64), buf.readUtf(16), buf.readUtf(16)
            )
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
