package io.github.chronicle.core.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

public final class ManagedBlockSetupCommands {
    private ManagedBlockSetupCommands() { }
    public static LiteralArgumentBuilder<ServerCommandSource> tree() {
        return literal("setup").requires(s->s.hasPermissionLevel(2))
                .then(literal("inspect").executes(c->run(c.getSource(),"inspect","")))
                .then(literal("review").then(argument("action",StringArgumentType.string()).suggests((c,b)->{
                    try{return SetupCommandSuggestions.quoted(ManagedBlockSetup.choices(c.getSource(),ManagedBlockSetup.lookedAt(c.getSource())).stream().map(ManagedBlockSetup.Choice::id),b);}
                    catch(RuntimeException unavailable){return b.buildFuture();}
                }).executes(c->run(c.getSource(),"review",StringArgumentType.getString(c,"action")))))
                .then(literal("confirm").executes(c->run(c.getSource(),"confirm","")))
                .then(literal("cancel").executes(c->run(c.getSource(),"cancel","")));
    }
    private static int run(ServerCommandSource source,String operation,String action) {
        try {
            if(!source.hasPermissionLevel(2))throw new IllegalStateException("Operator permission level 2 is required.");
            String result;
            if(operation.equals("confirm"))result=ManagedBlockSetup.confirm(source,null);
            else if(operation.equals("cancel")){ManagedBlockSetup.discard(source);result="Block setup review cancelled; no setup changed.";}
            else {
                var target=ManagedBlockSetup.lookedAt(source);
                if(operation.equals("review"))result=ManagedBlockSetup.review(source,target,action);
                else {
                    var choices=ManagedBlockSetup.choices(source,target);
                    for(var choice:choices)source.sendFeedback(()->Text.literal(choice.id()+" · "+choice.label()+" · "+(choice.refusal().isBlank()?choice.description():choice.refusal())),false);
                    result=choices.size()+" block setup actions available.";
                }
            }
            String message=result;source.sendFeedback(()->Text.literal(message),false);return 1;
        }catch(Exception error){source.sendError(Text.literal(java.util.Objects.requireNonNullElse(error.getMessage(),"Block setup failed; inspect the server log.")));return 0;}
    }
}
