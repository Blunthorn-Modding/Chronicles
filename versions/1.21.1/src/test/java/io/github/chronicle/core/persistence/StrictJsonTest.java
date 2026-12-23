package io.github.chronicle.core.persistence;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.StringReader;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StrictJsonTest {
    @Test void acceptsStandardJsonWithEscapesAndNumbers() throws Exception {
        String text = "{\"a\":[true,false,null,-0.25e+2,\"line\\n\\u00e4\"],\"b\":{}}";
        try (var reader = StrictJson.reader(new StringReader(text))) {
            assertEquals(5, JsonParser.parseReader(reader).getAsJsonObject().getAsJsonArray("a").size());
        }
    }

    @Test void rejectsLegacyGsonExtensionsAndMalformedValues() {
        for (String text : new String[]{"TRUE", "Null", "[01]", "[+1]", "[1.]", "[.1]", "[1e]",
                "[NaN]", "[Infinity]", "[1,]", "{\"a\":1,}", "{a:1}", "{'a':1}", "/*x*/{}",
                "{} {}", "\"raw\nline\"", "\"\\x20\"", "\"\\u00xz\"", "\"\\'\"", "", "["}) {
            assertThrows(IOException.class, () -> StrictJson.reader(new StringReader(text)), text);
        }
    }

    @Test void preservesKeysForExistingDuplicateFieldValidation() throws Exception {
        try (var reader = StrictJson.reader(new StringReader("{\"a\":1,\"a\":2}"))) {
            reader.beginObject();
            assertEquals("a", reader.nextName()); assertEquals(1, reader.nextInt());
            assertEquals("a", reader.nextName()); assertEquals(2, reader.nextInt());
            reader.endObject();
        }
    }
}
