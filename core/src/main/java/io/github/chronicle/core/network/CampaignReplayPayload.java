package io.github.chronicle.core.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/** Signals clients to discard views of a campaign that has just been archived. */
public record CampaignReplayPayload() implements CustomPayload {
    public static final CampaignReplayPayload INSTANCE = new CampaignReplayPayload();
    public static final Id<CampaignReplayPayload> ID = new Id<>(Identifier.of("chronicle_core", "campaign_replay_v1"));

    public static void register() { PayloadTypeRegistry.playS2C().register(ID, PacketCodec.unit(INSTANCE)); }
    @Override public Id<CampaignReplayPayload> getId() { return ID; }
}
