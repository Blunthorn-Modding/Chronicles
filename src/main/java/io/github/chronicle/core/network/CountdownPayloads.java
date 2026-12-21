package io.github.chronicle.core.network;

import io.github.chronicle.core.play.PublicCountdown;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import java.util.UUID;

public final class CountdownPayloads {
    public static final UUID NONE = new UUID(0, 0);
    private CountdownPayloads() { }

    public record Request(UUID request, UUID revision, boolean stop, String label, int seconds) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("chronicle_core", "countdown_request_v1"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.ofStatic(
                (buf, value) -> {
                    buf.writeUuid(value.request); buf.writeUuid(value.revision); buf.writeBoolean(value.stop);
                    buf.writeString(value.label, PublicCountdown.MAX_LABEL); buf.writeVarInt(value.seconds);
                }, buf -> new Request(buf.readUuid(), buf.readUuid(), buf.readBoolean(),
                        buf.readString(PublicCountdown.MAX_LABEL), buf.readVarInt()));
        @Override public Id<Request> getId() { return ID; }
    }

    public record View(UUID revision, boolean available, boolean manager, String label, int duration,
                       int remaining, boolean paused, UUID response, String error) implements CustomPayload {
        public static final Id<View> ID = new Id<>(Identifier.of("chronicle_core", "countdown_view_v1"));
        public static final PacketCodec<RegistryByteBuf, View> CODEC = PacketCodec.ofStatic(
                (buf, value) -> {
                    buf.writeUuid(value.revision); buf.writeBoolean(value.available); buf.writeBoolean(value.manager);
                    buf.writeString(value.label, PublicCountdown.MAX_LABEL); buf.writeVarInt(value.duration);
                    buf.writeVarInt(value.remaining); buf.writeBoolean(value.paused); buf.writeUuid(value.response);
                    buf.writeString(value.error, 256);
                }, buf -> new View(buf.readUuid(), buf.readBoolean(), buf.readBoolean(),
                        buf.readString(PublicCountdown.MAX_LABEL), buf.readVarInt(), buf.readVarInt(),
                        buf.readBoolean(), buf.readUuid(), buf.readString(256)));
        public boolean present() { return duration > 0; }
        @Override public Id<View> getId() { return ID; }
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(View.ID, View.CODEC);
    }
}
