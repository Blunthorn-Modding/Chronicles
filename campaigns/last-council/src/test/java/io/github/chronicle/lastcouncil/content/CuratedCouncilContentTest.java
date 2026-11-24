package io.github.chronicle.lastcouncil.content;

import io.github.chronicle.lastcouncil.house.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CuratedCouncilContentTest {
    @Test void freshContentDrawsForSmallAndFullCastsWithoutCandidateOrSupplierAssumptions() throws Exception {
        CouncilContent content;
        try(var stream=getClass().getResourceAsStream("/data/last_council/chronicle/houses.json")) {
            content=CouncilContentJson.decode(Objects.requireNonNull(stream).readAllBytes());
        }
        assertEquals(content,CouncilContentJson.decode(CouncilContentJson.encode(content)));
        var houses=content.houses().keySet().stream().sorted().toList();
        int needs=0;
        for(int size:List.of(1,2,5,16))for(int seed=0;seed<32;seed++) {
            Map<UUID,HouseAssignment> assignments=new LinkedHashMap<>();
            for(int i=0;i<size;i++) {
                var owner=new UUID(0,i+1);
                assignments.put(owner,new HouseAssignment(owner,houses.get(i),true,seed%2==0));
            }
            var roster=new HouseRoster(1,assignments);
            var cast=HouseCastGenerator.generate(content,roster,seed);
            assertEquals(cast,HouseCastGenerator.generate(content,roster,seed));
            for(var paper:cast.papers().values()) {
                assertEquals(2,paper.secrets().size());assertEquals(2,paper.goals().size());
                assertTrue(paper.secrets().stream().noneMatch(text->text.contains("${")));
            }
            for(var entry:cast.assignedNeeds().entrySet()) {
                var need=content.drawRules().needs().stream().filter(n->n.id().equals(entry.getValue().sourceId())).findFirst().orElseThrow();
                var consumer=cast.papers().get(entry.getKey()).houseId();
                assertTrue(cast.effectiveOffers().entrySet().stream().anyMatch(offer->!offer.getKey().equals(consumer)&&offer.getValue().contains(need.resourceId())));
            }
            if(size==1)assertTrue(cast.assignedNeeds().isEmpty());
            needs+=cast.assignedNeeds().size();
        }
        assertTrue(needs>0,"Curated defaults must actually produce some needs");
    }
}
