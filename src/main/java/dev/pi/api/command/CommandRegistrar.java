package dev.pi.api.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;

import java.util.Set;

public interface CommandRegistrar {

    void register(Object owner, LiteralArgumentBuilder<CommandSourceStack> command, Set<String> aliases);

    void registerSubcommand(Object owner, String parent, LiteralArgumentBuilder<CommandSourceStack> subcommand);
}