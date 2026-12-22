package dev.rylex.gmstructureprinter.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import dev.rylex.gmstructureprinter.GuideMeStructurePrinter;
import dev.rylex.gmstructureprinter.print.Blueprint;
import dev.rylex.gmstructureprinter.print.PrintMode;
import dev.rylex.gmstructureprinter.print.PrintReport;
import dev.rylex.gmstructureprinter.print.PrintService;
import dev.rylex.gmstructureprinter.print.PrintSettings;
import dev.rylex.gmstructureprinter.strict.StructureReader;
import java.util.List;
import java.util.Optional;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = GuideMeStructurePrinter.MOD_ID)
public final class PrinterCommand {
    private static final DynamicCommandExceptionType NO_STRUCTURE = new DynamicCommandExceptionType(
            id -> Component.translatable("gmstructureprinter.command.no_structure", String.valueOf(id)));

    private PrinterCommand() {}

    @SubscribeEvent
    static void register(RegisterCommandsEvent event) {
        var at = Commands.argument("pos", BlockPosArgument.blockPos());
        for (PrintMode mode : PrintMode.values()) {
            at.then(Commands.literal(mode.getSerializedName()).executes(context -> print(context, mode)));
        }
        at.executes(context -> print(context, PrintMode.PLACE));
        event.getDispatcher()
                .register(Commands.literal(GuideMeStructurePrinter.MOD_ID)
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("print")
                                .then(Commands.argument("structure", IdentifierArgument.id())
                                        .suggests((context, builder) -> SharedSuggestionProvider.suggestResource(
                                                context.getSource()
                                                        .getServer()
                                                        .getStructureManager()
                                                        .listTemplates(),
                                                builder))
                                        .then(at))));
    }

    private static int print(CommandContext<CommandSourceStack> context, PrintMode mode) throws CommandSyntaxException {
        ServerPlayer player = context.getSource().getPlayerOrException();
        Identifier id = IdentifierArgument.getId(context, "structure");
        var template =
                player.level().getServer().getStructureManager().get(id).orElseThrow(() -> NO_STRUCTURE.create(id));
        Blueprint blueprint = StructureReader.read(template.save(new CompoundTag()), player.registryAccess());
        PrintReport report = PrintService.printNow(
                player,
                PrintService.request(
                                Optional.empty(),
                                blueprint,
                                BlockPosArgument.getLoadedBlockPos(context, "pos"),
                                PrintSettings.DEFAULT.withMode(mode))
                        .confirmed(List.of()));
        if (report.status().isSuccess()) {
            context.getSource().sendSuccess(report::message, false);
            return Command.SINGLE_SUCCESS;
        }
        context.getSource().sendFailure(report.message());
        report.items().forEach(line -> context.getSource()
                .sendFailure(Component.translatable(
                        "gmstructureprinter.line", line.count(), line.item().getHoverName())));
        return 0;
    }
}
