package io.github.chronicle.core.menu;

import com.google.gson.Gson;
import io.github.chronicle.core.loot.LootEntry;
import io.github.chronicle.core.loot.LootType;
import io.github.chronicle.core.menu.CoreMenuModel.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.stream.IntStream;
import static org.junit.jupiter.api.Assertions.*;

class CoreMenuModelTest {
    private final Gson gson=new Gson();

    @Test void clockAndFeedbackDoNotRebuildControlsButAuthorityAndContentDo() {
        var a=view(true,"","10s","",List.of(),null);
        var b=view(true,"","11s","Saved",List.of(),null);
        assertTrue(a.sameControls(b));
        var changed=view(true,"Operation pending","11s","",List.of(),null);
        assertFalse(a.sameControls(changed));
        var entries=List.of(new Entry("test:site","Site","Region","REGION","",1));
        assertFalse(a.sameControls(view(true,"","10s","",entries,null)));
    }

    @Test void ordinaryPlayerEnvelopeRejectsPrivateStateAndControls() {
        var player=new Entry("player","My account","Own account","PLAYER","",0);
        var own=new Detail("player","My account","Participation",List.of(),List.of(new Control(Action.CARD_OPEN,"My card",true,"",false,"")),null,null,null);
        assertDoesNotThrow(()->publicView("","",List.of(player),own));
        assertThrows(IllegalArgumentException.class,()->publicView("Inspect config/chronicle/recovery.json","",List.of(player),own));
        assertThrows(IllegalArgumentException.class,()->publicView("","123s",List.of(player),own));
        assertThrows(IllegalArgumentException.class,()->publicView("","",List.of(player,new Entry("someone_else","Other account","","PLAYER","",0)),own));
        var management=new Detail("player","Account","",List.of(),List.of(new Control(Action.EDIT_ON,"Edit",true,"",false,"")),null,null,null);
        assertThrows(IllegalArgumentException.class,()->publicView("","",List.of(player),management));
    }

    @Test void boundedSnapshotRoundtripRetainsWholeLootAndComponents() {
        var entries=IntStream.range(0,LootType.MAX_ENTRIES).mapToObj(i->new LootEntry("minecraft:bread",i+1,1,2,"{\"minecraft:custom_name\":\"Keepsake\"}")).toList();
        var type=new LootType("test:cache","Cache","Server table",3,2.5,entries);
        var detail=new Detail(type.id(),type.label(),type.description(),List.of(),List.of(),type,null,null);
        var original=view(true,"","","",List.of(),detail);
        var decoded=gson.fromJson(gson.toJson(original),View.class);
        assertEquals(original,decoded);assertEquals(LootType.MAX_ENTRIES,decoded.detail().loot().entries().size());
        assertTrue(decoded.detail().loot().entries().getLast().componentsJson().contains("Keepsake"));
    }

    @Test void invalidAndOversizedIncomingViewsFailAtConstruction() {
        assertEquals(256,new Picker("EVENT_TARGET","x".repeat(256),0,1,List.of()).query().length());
        assertThrows(IllegalArgumentException.class,()->new Picker("EVENT_TARGET","x".repeat(257),0,1,List.of()));
        assertEquals(320,new Entry("x".repeat(320),"x","","POINT","",0).id().length());
        assertThrows(IllegalArgumentException.class,()->new Entry("x".repeat(321),"x","","POINT","",0));
        var tooMany=IntStream.range(0,13).mapToObj(i->new Entry("p"+i,"p","","POINT","",0)).toList();
        assertThrows(IllegalArgumentException.class,()->view(true,"","","",tooMany,null));
        assertThrows(RuntimeException.class,()->gson.fromJson("{\"token\":0}",View.class));
    }

    @Test void subtypeUpdateControlRetainsTheRegisteredIdentifier() {
        String subtype = "test:" + "x".repeat(155);
        var control = new Control(Action.SITE_SUBTYPE_UPDATE, "Update template", true, "", false, subtype);
        assertEquals(control, gson.fromJson(gson.toJson(control), Control.class));
        assertThrows(IllegalArgumentException.class,
                () -> new Control(Action.SITE_SUBTYPE_UPDATE, "Update template", true, "", false, subtype + "x"));
        assertThrows(IllegalArgumentException.class,
                () -> new Control(Action.SITE_SUBTYPES_OPEN, "Choose subtypes", true, "", false, subtype));
    }

    @Test void typedBlockPolicyIsBoundedPrivateAndPartOfControlIdentity() {
        var type = new BlockLimitType("test:forge","test:forge","Forge","Station",1,2,false);
        var form = new BlockLimitsForm(4,true,"",true,"","test:forge",List.of(type));
        var original = new View(1,Page.SETUP,0,1,"POINT","limit:test:forge","PAUSED",1,true,true,true,"","","",true,List.of(),null,null,false,form);
        assertEquals(original,gson.fromJson(gson.toJson(original),View.class));
        assertEquals(type,form.selected());
        var without = new View(1,Page.SETUP,0,1,"POINT","limit:test:forge","PAUSED",1,true,true,true,"","","",true,List.of(),null,null,false);
        assertFalse(original.sameControls(without));
        assertThrows(IllegalArgumentException.class,()->new View(1,Page.PLAYERS,0,1,"POINT","player","PAUSED",1,false,false,false,"","","",true,List.of(),null,null,false,form));
        assertThrows(IllegalArgumentException.class,()->new BlockLimitType("test:forge","test:forge","Forge","",-1,2,false));
        assertThrows(IllegalArgumentException.class,()->new BlockLimitsForm(4,true,"",true,"","missing:type",List.of(type)));
        assertThrows(IllegalArgumentException.class,()->new BlockLimitsForm(4,true,"",true,"","",List.of(type,type)));
        var tooMany = IntStream.range(0,13).mapToObj(i->new BlockLimitType("test:t"+i,"test:t"+i,"Type "+i,"",0,1,false)).toList();
        assertThrows(IllegalArgumentException.class,()->new BlockLimitsForm(4,true,"",false,"off","",tooMany));
        assertThrows(IllegalArgumentException.class,()->new BlockLimitsForm(4,false,"Unavailable",true,"","",List.of()));
    }

    @Test void areaAndDepartureFormsRemainTypedInThePrivateDetailEnvelope() {
        var site = new Entry("test:gangplank","Gangplank","Exact boarding block","BLOCK","",3);
        var region = new Entry("test:deck","Deck","Boarding bounds","REGION","",4);
        var area = new Entry("test:ship","Ship","Saved ship states","AREA","",5);
        var areaForm = new AreaForm("test:ship","Ship",5,"minecraft:overworld","0,64,0","2,66,2",true,false,false,false,List.of("Departure: test:ferry"),"","","");
        var departure = new DepartureForm("test:ferry","Ferry",2,site.id(),site.revision(),region.id(),region.revision(),area.id(),"start","Board now?","This cannot be undone.",false,false,List.of(site),List.of(region),List.of(area));
        var detail = new Detail("test:ferry","Ferry","Departure point",List.of(),List.of(),null,null,null,null,null,null,null,areaForm,departure);
        assertEquals(detail,gson.fromJson(gson.toJson(detail),Detail.class));
    }

    private static View view(boolean op,String hold,String clock,String message,List<Entry> entries,Detail detail) {
        return new View(1,Page.LOOT_TABLES,0,1,"POINT","test:cache","PAUSED",2,false,true,op,hold,clock,message,true,entries,detail,null,false);
    }
    private static View publicView(String hold,String clock,List<Entry> entries,Detail detail) {
        return new View(1,Page.PLAYERS,0,1,"POINT","player","PAUSED",2,false,false,false,hold,clock,"",true,entries,detail,null,false);
    }
}
