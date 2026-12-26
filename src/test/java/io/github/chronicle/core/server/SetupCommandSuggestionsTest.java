package io.github.chronicle.core.server;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SetupCommandSuggestionsTest {
    @Test void completionsParseAsOneStringWithQuotedAndUnquotedPrefixes() throws Exception {
        for(String prefix:new String[]{"","quiet_","\"quiet_"}) {
            var result=SetupCommandSuggestions.quoted(Stream.of("quiet_below:source_city"),new SuggestionsBuilder(prefix,0)).join();
            assertEquals(1,result.getList().size());
            var reader=new StringReader(result.getList().getFirst().getText());
            assertEquals("quiet_below:source_city",StringArgumentType.string().parse(reader));
            assertFalse(reader.canRead());
        }
    }
}
