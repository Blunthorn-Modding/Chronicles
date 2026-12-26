package io.github.chronicle.core.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.chronicle.core.authoring.AuthoringSite;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/** Canonical command adapter; the owning subtype still decides policy and storage. */
public final class RegionSubtypeCommands {
    private RegionSubtypeCommands() { }
    public static LiteralArgumentBuilder<ServerCommandSource> tree() {
        var root = literal("subtypes").requires(s -> s.hasPermissionLevel(2));
        root.then(literal("list").then(region().executes(c -> run(c.getSource(), StringArgumentType.getString(c,"region"), "", "list"))));
        for (String operation : new String[]{"add", "remove", "update"}) {
            root.then(literal(operation).then(region().then(argument("subtype", StringArgumentType.string())
                    .suggests((c,b) -> SetupCommandSuggestions.quoted(SiteSubtypes.definitions().stream()
                            .filter(d -> d.kinds().contains(SiteSubtypes.Kind.REGION)).map(SiteSubtypes.Definition::id), b))
                    .executes(c -> run(c.getSource(), StringArgumentType.getString(c,"region"), StringArgumentType.getString(c,"subtype"), operation)))));
        }
        return root;
    }
    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<ServerCommandSource,String> region() {
        return argument("region", StringArgumentType.string()).suggests((c,b) -> SetupCommandSuggestions.quoted(
                AuthoringRuntime.get(c.getSource().getServer()).service().state().sites().values().stream()
                        .filter(AuthoringSite.Region.class::isInstance).map(AuthoringSite::id), b));
    }
    private static int run(ServerCommandSource source,String id,String subtype,String operation) {
        try {
            if(!source.hasPermissionLevel(2))throw new IllegalStateException("Operator permission level 2 is required.");
            var site=AuthoringRuntime.get(source.getServer()).service().state().sites().get(id);
            if(!(site instanceof AuthoringSite.Region))throw new IllegalArgumentException("Choose an existing Region.");
            String result;
            if(operation.equals("list")) {
                var choices=SiteSubtypes.choices(source.getServer(),site,source.getPlayer()!=null&&AuthoringRuntime.isAuthor(source.getPlayer())&&AuthoringRuntime.editable(source.getServer()));
                for(var entry:choices)source.sendFeedback(()->Text.literal(entry.id()+" · "+entry.label()+" · "+entry.kind()+" · "+entry.description()),false);
                result=choices.size()+" region subtypes available.";
            } else if(operation.equals("update"))result=SiteSubtypes.update(source,site,subtype);
            else result=SiteSubtypes.changeOne(source,site,subtype,operation.equals("add"));
            String message=result;source.sendFeedback(()->Text.literal(message),false);return 1;
        } catch(Exception error) { source.sendError(Text.literal(java.util.Objects.requireNonNullElse(error.getMessage(),"Subtype action failed; inspect the server log.")));return 0; }
    }
}
