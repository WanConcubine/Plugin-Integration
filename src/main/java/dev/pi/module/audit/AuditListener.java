package dev.pi.module.audit;

import dev.pi.api.event.PiEconomyPostTransactionEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class AuditListener {

    private static final Set<String> SENSITIVE_COMMANDS = Set.of(
            "login", "l", "register", "reg", "changepassword", "changepw", "auth"
    );

    private final AuditModule module;
    private final Map<UUID, OpenContainer> openContainers = new ConcurrentHashMap<>();

    public AuditListener(AuditModule module) {
        this.module = module;
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!module.logBlocks()) {
            return;
        }
        if (event.getLevel() instanceof Level level && level.isClientSide()) {
            return;
        }
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        BlockPos pos = event.getPos();
        module.enqueue(AuditRecord.create(
                "block_break",
                player.getUUID(),
                player.getGameProfile().getName(),
                AuditFormat.dimension(event.getLevel()),
                pos.getX(), pos.getY(), pos.getZ(),
                AuditFormat.blockId(event.getState()),
                AuditFormat.state(event.getState()),
                AuditFormat.state(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()),
                null,
                "player"
        ));
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!module.logBlocks()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        BlockSnapshot snapshot = event.getBlockSnapshot();
        if (snapshot.getLevel() instanceof Level level && level.isClientSide()) {
            return;
        }
        BlockPos pos = snapshot.getPos();
        module.enqueue(AuditRecord.create(
                "block_place",
                player.getUUID(),
                player.getGameProfile().getName(),
                snapshot.getDimension().location().toString(),
                pos.getX(), pos.getY(), pos.getZ(),
                AuditFormat.blockId(event.getPlacedBlock()),
                AuditFormat.state(snapshot.getState()),
                AuditFormat.state(event.getPlacedBlock()),
                null,
                "player"
        ));
    }

    @SubscribeEvent
    public void onContainerInteract(PlayerInteractEvent.RightClickBlock event) {
        if (!module.logContainers()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getHitVec().getBlockPos();
        if (level.getBlockEntity(pos) instanceof Container container) {
            openContainers.put(player.getUUID(), new OpenContainer(
                level.dimension().location().toString(),
                pos.immutable(),
                AuditFormat.snapshot(container, level.registryAccess())));
        }
    }

    @SubscribeEvent
    public void onContainerClose(PlayerContainerEvent.Close event) {
        if (!module.logContainers()) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        OpenContainer open = openContainers.remove(player.getUUID());
        if (open == null) {
            return;
        }
        ServerLevel level = player.serverLevel();
        if (!level.dimension().location().toString().equals(open.world())) {
            return;
        }
        if (!(level.getBlockEntity(open.pos()) instanceof Container container)) {
            return;
        }
        ContainerSnapshot before = open.snapshot();
        ContainerSnapshot after = AuditFormat.snapshot(container, level.registryAccess());
        if (before.sameSlots(after)) {
            return;
        }
        BlockPos pos = open.pos();
        AuditRecord record = AuditRecord.create(
                AuditFormat.containerAction(before, after),
                player.getUUID(),
                player.getGameProfile().getName(),
                open.world(),
                pos.getX(), pos.getY(), pos.getZ(),
                AuditFormat.blockId(level.getBlockState(pos)),
                null,
                null,
                AuditFormat.containerDiff(before, after),
                "player"
        );
        module.enqueue(new AuditEntry(record, before, after));
    }

    @SubscribeEvent
    public void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!module.logSessions() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        recordSession(player, "session_join");
    }

    @SubscribeEvent
    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!module.logSessions() || !(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        recordSession(player, "session_quit");
    }

    @SubscribeEvent
    public void onEconomyPost(PiEconomyPostTransactionEvent event) {
        if (!module.logEconomy()) {
            return;
        }
        UUID player = event.to() != null ? event.to() : event.from();
        String itemData = "from=" + event.from()
                + ";to=" + event.to()
                + ";amount=" + event.amount()
                + ";status=" + event.status()
                + ";reason=" + event.reason()
                + ";reference=" + event.reference();
        module.enqueue(AuditRecord.create(
                "economy_transaction",
                player,
                player == null ? "economy" : player.toString(),
                "minecraft:overworld",
                0, 0, 0,
                event.amount() + " " + event.reason(),
                null,
                null,
                itemData,
                "economy"
        ));
    }

    private void recordSession(ServerPlayer player, String action) {
        ServerLevel level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        module.enqueue(AuditRecord.create(
                action,
                player.getUUID(),
                player.getGameProfile().getName(),
                level.dimension().location().toString(),
                pos.getX(), pos.getY(), pos.getZ(),
                action,
                null,
                null,
                null,
                "player"
        ));
    }

    @SubscribeEvent
    public void onCommand(CommandEvent event) {
        if (!module.logCommands()) {
            return;
        }
        var parseResults = event.getParseResults();
        var source = parseResults.getContext().getSource();
        String raw = parseResults.getReader().getString().trim();
        if (raw.isEmpty()) {
            return;
        }
        if (raw.startsWith("/")) {
            raw = raw.substring(1);
        }
        String command = redact(raw);
        var entity = source.getEntity();
        UUID playerId = entity == null ? null : entity.getUUID();
        BlockPos pos = entity == null ? BlockPos.ZERO : entity.blockPosition();
        String world = source.getLevel() == null
                ? "minecraft:overworld"
                : source.getLevel().dimension().location().toString();
        module.enqueue(AuditRecord.create(
                "command",
                playerId,
                source.getTextName(),
                world,
                pos.getX(), pos.getY(), pos.getZ(),
                command,
                null,
                null,
                null,
                entity == null ? "console" : "player"
        ));
    }

    private static String redact(String command) {
        int space = command.indexOf(' ');
        String head = (space < 0 ? command : command.substring(0, space)).toLowerCase();
        return SENSITIVE_COMMANDS.contains(head) && space >= 0 ? command.substring(0, space) + " ***" : command;
    }

    private record OpenContainer(String world, BlockPos pos, ContainerSnapshot snapshot) {
    }
}