package io.github.chronicle.core.profile;

import io.github.chronicle.core.network.ProfilePayloads;
import io.github.chronicle.core.server.Profiles;
import net.minecraft.text.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PublicDisplayNamesTest {
    private static final UUID OWNER = new UUID(0, 1);
    private static final UUID OTHER = new UUID(0, 2);
    @AfterEach void clear() { Profiles.clearClientNames(); }

    @Test void playerListLookupUsesThePublicUuidCacheWithoutNeedingAnEntity() {
        Text fallback = Text.literal("MinecraftAccount");
        assertSame(fallback, Profiles.clientDisplayName(OWNER, fallback));
        Profiles.receiveDisplayName(new ProfilePayloads.DisplayName(OWNER, "Rowan Vale"));
        assertEquals("Rowan Vale", Profiles.clientDisplayName(OWNER, fallback).getString());
        assertSame(fallback, Profiles.clientDisplayName(OTHER, fallback));
    }

    @Test void editsAndRemovalImmediatelyReplaceTheRenderedName() {
        Text fallback = Text.literal("MinecraftAccount");
        Profiles.receiveDisplayName(new ProfilePayloads.DisplayName(OWNER, "Rowan Vale"));
        Profiles.receiveDisplayName(new ProfilePayloads.DisplayName(OWNER, "Éira North"));
        assertEquals("Éira North", Profiles.clientDisplayName(OWNER, fallback).getString());
        Profiles.receiveDisplayName(new ProfilePayloads.DisplayName(OWNER, ""));
        assertSame(fallback, Profiles.clientDisplayName(OWNER, fallback));
    }

    @Test void disconnectClearsEveryCachedName() {
        Text fallback = Text.literal("MinecraftAccount");
        Profiles.receiveDisplayName(new ProfilePayloads.DisplayName(OWNER, "Rowan Vale"));
        Profiles.receiveDisplayName(new ProfilePayloads.DisplayName(OTHER, "Éira North"));
        Profiles.clearClientNames();
        assertSame(fallback, Profiles.clientDisplayName(OWNER, fallback));
        assertSame(fallback, Profiles.clientDisplayName(OTHER, fallback));
    }
}
