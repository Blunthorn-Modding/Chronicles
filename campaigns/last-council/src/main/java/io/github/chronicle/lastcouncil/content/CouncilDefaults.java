package io.github.chronicle.lastcouncil.content;

import io.github.chronicle.core.eventpool.EventPoolDefinition;
import io.github.chronicle.core.play.*;
import io.github.chronicle.core.scenario.EventTemplate;
import java.util.*;

/** Editable reusable defaults. Every meeting call uses Core's existing source-occurrence path. */
public final class CouncilDefaults {
    private static final String COMPLICATION_POOL = "last_council:complications";

    private CouncilDefaults() { }
    public static EventTemplate meetingCall() {
        return new EventTemplate("last_council:council_call","Call Council",
                "The Chancellor calls the houses to gather. Each accepted call plays the configured message and sound.",
                "The Chancellor calls the houses to Council.","minecraft:block.bell.use",
                ObservationCatalog.Audience.PARTICIPANTS,"",PlayState.Mode.SYSTEM,"",0,List.of(),Map.of(),List.of(),
                new EventSource("last_council:council_called","council",""),List.of(),EventOccurrencePolicy.PER_SOURCE_OCCURRENCE);
    }
    public static List<EventTemplate> complications() {
        return List.of(
                interruption("guard_orders", "Two orders for the guard",
                        "The captain of the Crown guard has received two orders bearing the royal seal. One puts the late " +
                        "king’s chief adviser in command until a successor is chosen. The other gives that authority to " +
                        "the Council. The captain has put both orders aside and asks for a fresh instruction."),
                interruption("clerk_protection", "The clerk asks for protection",
                        "A treasury clerk has sent a copy of a payment record. The Crown paid for three supply depots that " +
                        "were never built. The clerk has more records and asks for safe passage and protection from " +
                        "dismissal for anyone who comes forward."),
                interruption("border_towns_promise", "A promise to the border towns",
                        "A signed letter from the late king promises that soldiers will no longer be lodged in private " +
                        "homes in the border towns. The towns have sent the letter to the palace and ask the Council to " +
                        "honour it. The garrisons say they have nowhere else ready for the soldiers to sleep."),
                interruption("winter_wagons", "The winter wagons turn back",
                        "A bridge on the northern road has washed out. The wagons carrying winter grain turned back with " +
                        "their cargo intact. The carriers can take the long road, but they want the extra cost covered " +
                        "before they set out. The towns waiting for that grain have asked for an answer."),
                interruption("vask_crossing", "Vask closes the crossing",
                        "Vask, the kingdom across the eastern border, has detained two Crown customs officers on its side " +
                        "of the crossing. Vask offers to send them home and reopen the crossing if the Crown removes a new " +
                        "toll post there."),
                interruption("rheven_repayment", "A year to pay",
                        "A Crown debt is due this week. The lenders in Rheven, the trading country across the sea, offer " +
                        "another year to pay. In return, they want ships from Rheven to unload ahead of local ships at " +
                        "Crown docks for that year."),
                interruption("emergency_collectors", "The tax collectors stayed",
                        "Several towns say Crown collectors are still charging the emergency tax raised by the late king. " +
                        "The written order ended the tax on his death. The towns ask for the collections to stop and for " +
                        "the money already taken to be returned."),
                interruption("sealed_letters", "Sealed letters",
                        "Towns in several provinces report that House guards have been opening letters carried across " +
                        "their borders. The towns offer to pay for a shared courier service if the Council protects sealed " +
                        "letters from routine searches."),
                interruption("royal_farm_sales", "The Crown is selling its farms",
                        "A Crown land agent has sent eviction notices to families on royal farms that are about to be " +
                        "sold. The families have sent a delegation to the palace road. They ask the Council to let them " +
                        "stay and pay rent to whoever buys the land."),
                interruption("royal_family_court", "Who judges the ruler’s family?",
                        "Judges in the capital have referred a case to the Council. The accused asked to be heard by a " +
                        "judge who is also his uncle. The judges ask who should hear complaints against the next ruler’s " +
                        "House. A petition from the capital asks the candidates to say whether they would let that same " +
                        "court hear complaints against their own family.")
        );
    }

    private static EventTemplate interruption(String id, String label, String text) {
        return new EventTemplate("last_council:" + id, label, "Interrupts Council business with news for the Houses.",
                label + "\n" + text, "minecraft:block.wooden_door.close", ObservationCatalog.Audience.PARTICIPANTS, "",
                PlayState.Mode.MANUAL, "", 0, List.of(), Map.of(), List.of(),
                EventSource.empty(), List.of(), EventOccurrencePolicy.ONCE);
    }

    public static EventPoolDefinition complicationPool() {
        return new EventPoolDefinition(COMPLICATION_POOL, "Council complications",
                complications().stream().map(event -> new EventPoolDefinition.Entry(event.id(), 1)).toList());
    }

    /** Identifies the original unedited pool when upgrading server configuration. */
    public static EventPoolDefinition previousComplicationPool() {
        return new EventPoolDefinition(COMPLICATION_POOL, "Council complications",
                List.of("broken_seal", "missing_ledger", "unsigned_codicil", "late_caravan", "empty_chalice").stream()
                        .map(id -> new EventPoolDefinition.Entry("last_council:" + id, 1)).toList());
    }
}
