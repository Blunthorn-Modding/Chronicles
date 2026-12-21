package io.github.chronicle.core.network;

import io.github.chronicle.core.trade.VillagerTradePolicy;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Private operator editor transport, scoped to a single profession and level. */
public final class VillagerTradeEditorPayloads {
    private VillagerTradeEditorPayloads() {}
    public static void register() {
        PayloadTypeRegistry.playC2S().register(Request.ID, Request.CODEC);
        PayloadTypeRegistry.playS2C().register(Response.ID, Response.CODEC);
    }
    public enum Action { SELECT, SAVE, REBUILD, CLOSE }

    public record Request(UUID token, Action action, long revision, String profession, int level, String data) implements CustomPayload {
        public static final Id<Request> ID = new Id<>(Identifier.of("chronicle_core", "villager_trade_request"));
        public static final PacketCodec<RegistryByteBuf, Request> CODEC = PacketCodec.ofStatic((buf, value) -> {
            buf.writeUuid(value.token); buf.writeEnumConstant(value.action); buf.writeLong(value.revision);
            buf.writeString(value.profession, 128); buf.writeVarInt(value.level); buf.writeString(value.data, 65536);
        }, buf -> new Request(buf.readUuid(), buf.readEnumConstant(Action.class), buf.readLong(), buf.readString(128), buf.readVarInt(), buf.readString(65536)));
        public Request {
            if (token == null || action == null || revision < 0 || profession == null || profession.length() > 128
                    || level < 1 || level > 5 || data == null || data.length() > 65536) throw new IllegalArgumentException("Invalid trade editor request.");
        }
        @Override public Id<Request> getId() { return ID; }
    }

    public record Response(UUID token, boolean open, long revision, String data, String notice, boolean editable) implements CustomPayload {
        public static final Id<Response> ID = new Id<>(Identifier.of("chronicle_core", "villager_trade_response"));
        public static final PacketCodec<RegistryByteBuf, Response> CODEC = PacketCodec.ofStatic((buf, value) -> {
            buf.writeUuid(value.token); buf.writeBoolean(value.open); buf.writeLong(value.revision); buf.writeString(value.data, 262144);
            buf.writeString(value.notice, 512); buf.writeBoolean(value.editable);
        }, buf -> new Response(buf.readUuid(), buf.readBoolean(), buf.readLong(), buf.readString(262144), buf.readString(512), buf.readBoolean()));
        @Override public Id<Response> getId() { return ID; }
    }

    public record Sample(String buy, int buyCount, String second, int secondCount, String sell, int sellCount,
                         int maxUses, int experience, float multiplier, String description) {}
    public record NativeOffer(int index, String kind, Sample sample) {}
    public record View(List<String> professions, VillagerTradePolicy.Pool pool, List<NativeOffer> originals,
                       boolean refreshRequested) {}
}
