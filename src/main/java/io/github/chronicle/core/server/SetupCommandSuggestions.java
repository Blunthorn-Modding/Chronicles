package io.github.chronicle.core.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/** Namespaced IDs need quotes when inserted into a Brigadier string argument. */
final class SetupCommandSuggestions {
    private SetupCommandSuggestions() { }
    static CompletableFuture<Suggestions> quoted(Stream<String> values,SuggestionsBuilder builder) {
        String prefix=builder.getRemainingLowerCase();
        values.forEach(value->{
            String escaped=StringArgumentType.escapeIfRequired(value);
            if(value.toLowerCase(Locale.ROOT).startsWith(prefix)||escaped.toLowerCase(Locale.ROOT).startsWith(prefix))builder.suggest(escaped);
        });
        return builder.buildFuture();
    }
}
