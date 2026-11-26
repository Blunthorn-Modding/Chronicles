package io.github.chronicle.lastcouncil.network;

import io.github.chronicle.core.authoring.AuthoringRegistry;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;

public final class HouseStartPayloads {
    private HouseStartPayloads() { }

    public record Point(String id, long revision) {
        public static final Point NONE = new Point("", 0);
        private static final PacketCodec<RegistryByteBuf, Point> CODEC = PacketCodec.ofStatic(
                (buf, point) -> { buf.writeString(point.id(), 129); buf.writeVarLong(point.revision()); },
                buf -> new Point(buf.readString(129), buf.readVarLong()));
    }

    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Reply.ID, Reply.CODEC);
    }

    /** A missing selection opens the picker. An explicit empty Point clears the assignment. */
    public record Request(UUID id, String house, Point expected, Point selection) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("last_council", "house_start_request"));
        private static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.ofStatic((buf, request) -> {
            buf.writeUuid(request.id());
            buf.writeString(request.house(), 128);
            Point.CODEC.encode(buf, request.expected());
            buf.writeBoolean(request.selection() != null);
            if (request.selection() != null) Point.CODEC.encode(buf, request.selection());
        }, buf -> new Request(buf.readUuid(), buf.readString(128), Point.CODEC.decode(buf),
                buf.readBoolean() ? Point.CODEC.decode(buf) : null));

        @Override public Id<Request> getId() { return ID; }
    }

    public record Reply(UUID id, Point current, List<Point> options, String message) implements CustomPayload {
        public Reply {
            if (options.size() > AuthoringRegistry.MAX_SITES) throw new IllegalArgumentException("Too many saved Points.");
            options = List.copyOf(options);
        }
        public static final Id<Reply> ID = new Id<>(Identifier.of("last_council", "house_start_reply"));
        private static final PacketCodec<RegistryByteBuf, Reply> CODEC = PacketCodec.ofStatic((buf, reply) -> {
            buf.writeUuid(reply.id());
            Point.CODEC.encode(buf, reply.current());
            buf.writeVarInt(reply.options().size());
            for (Point point : reply.options()) Point.CODEC.encode(buf, point);
            buf.writeString(reply.message(), 512);
        }, buf -> {
            UUID id = buf.readUuid();
            Point current = Point.CODEC.decode(buf);
            int size = buf.readVarInt();
            if (size < 0 || size > AuthoringRegistry.MAX_SITES) throw new IllegalArgumentException("Invalid Point count.");
            List<Point> options = new ArrayList<>(size);
            for (int i = 0; i < size; i++) options.add(Point.CODEC.decode(buf));
            return new Reply(id, current, options, buf.readString(512));
        });

        @Override public Id<Reply> getId() { return ID; }
    }
}
