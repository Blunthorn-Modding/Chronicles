package io.github.chronicle.core.profile;

import io.github.chronicle.core.network.ProfilePayloads;
import io.github.chronicle.core.server.Profiles;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PublicPronounsTest {
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    @AfterEach void clear() { Profiles.clearClientNames(); }

    @Test void publicUpdateUsesTheSavedFieldsUnicodeAndPlainTextContract() {
        assertEquals("they/them", new ProfilePayloads.Pronouns(OWNER, "  they/them  ").pronouns());
        assertEquals("", new ProfilePayloads.Pronouns(OWNER, null).pronouns());
        assertEquals(32, new ProfilePayloads.Pronouns(OWNER, "\uD83C\uDF3B".repeat(32)).pronouns().codePointCount(0, 64));
        for (String invalid : new String[]{"x".repeat(33), "she\nher", "\u00A7cred"}) {
            assertThrows(IllegalArgumentException.class, () -> new ProfilePayloads.Pronouns(OWNER, invalid));
        }
    }

    @Test void liveReplacementClearAndServerDisconnectCannotLeaveStalePronouns() {
        UUID other = UUID.fromString("00000000-0000-0000-0000-000000000002");
        Profiles.receivePronouns(new ProfilePayloads.Pronouns(OWNER, "she/her"));
        Profiles.receivePronouns(new ProfilePayloads.Pronouns(other, "he/him"));
        Profiles.receivePronouns(new ProfilePayloads.Pronouns(OWNER, "they/them"));
        assertEquals("they/them", Profiles.clientPronouns(OWNER));
        assertEquals("he/him", Profiles.clientPronouns(other));
        Profiles.receivePronouns(new ProfilePayloads.Pronouns(OWNER, ""));
        assertEquals("", Profiles.clientPronouns(OWNER));
        assertEquals("he/him", Profiles.clientPronouns(other));
        Profiles.clearClientNames();
        assertEquals("", Profiles.clientPronouns(other));
    }
}
