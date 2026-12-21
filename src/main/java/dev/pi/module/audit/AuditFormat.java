package dev.pi.module.audit;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.RegistryOps;
import dev.pi.api.message.MessageService;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AuditFormat {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());
    private static final Pattern DURATION = Pattern.compile("(\\d+)([smhd])");
    private static final int MAX_TEXT = 8192;

    private AuditFormat() {
    }

    public static String state(BlockState state) {
        return BlockState.CODEC.encodeStart(JsonOps.INSTANCE, state)
                .result()
                .map(Object::toString)
                .map(value -> cap(value, MAX_TEXT))
                .orElse("{}");
    }

    public static BlockState parseState(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return BlockState.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json))
                .result()
                .orElse(null);
    }

    public static String dimension(LevelAccessor level) {
        return level instanceof Level concrete ? concrete.dimension().location().toString() : "minecraft:overworld";
    }

    public static String blockId(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    public static ContainerSnapshot snapshot(Container container, RegistryAccess registries) {
        int size = container.getContainerSize();
        List<String> slots = new ArrayList<>(size);
        int total = 0;
        for (int slot = 0; slot < size; slot++) {
            ItemStack stack = container.getItem(slot);
            total += stack.getCount();
            slots.add(stack.isEmpty() ? null : serialize(stack, registries));
        }
        return new ContainerSnapshot(size, slots, total);
    }

    public static String containerDiff(ContainerSnapshot before, ContainerSnapshot after) {
        return cap("before=[" + describe(before) + "];after=[" + describe(after) + "]", MAX_TEXT);
    }

    public static String containerAction(ContainerSnapshot before, ContainerSnapshot after) {
        if (after.totalItems() > before.totalItems()) {
            return "container_put";
        }
        if (after.totalItems() < before.totalItems()) {
            return "container_take";
        }
        return "container_change";
    }

    public static boolean matches(Container container, ContainerSnapshot snapshot, RegistryAccess registries) {
        if (snapshot == null || container.getContainerSize() != snapshot.size()) {
            return false;
        }
        for (int slot = 0; slot < snapshot.size(); slot++) {
            String expectedJson = snapshot.slots().get(slot);
            ItemStack actual = container.getItem(slot);
            if (expectedJson == null) {
                if (!actual.isEmpty()) {
                    return false;
                }
            } else {
                ItemStack expected = deserialize(expectedJson, registries);
                if (expected.isEmpty() || !ItemStack.matches(expected, actual)) {
                    return false;
                }
            }
        }
        return true;
    }

    public static boolean restore(Container container, ContainerSnapshot snapshot, RegistryAccess registries) {
        if (snapshot == null || container.getContainerSize() != snapshot.size()) {
            return false;
        }
        for (int slot = 0; slot < snapshot.size(); slot++) {
            String json = snapshot.slots().get(slot);
            container.setItem(slot, json == null ? ItemStack.EMPTY : deserialize(json, registries));
        }
        container.setChanged();
        return true;
    }

    public static String time(long epochMillis) {
        return TIME.format(Instant.ofEpochMilli(epochMillis));
    }

    public static Long durationStart(String raw, MessageService messages) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        Matcher matcher = DURATION.matcher(raw.trim().toLowerCase());
        if (!matcher.matches()) {
            throw new IllegalArgumentException(messages.getColored("audit.format.duration_invalid"));
        }
        long amount = Long.parseLong(matcher.group(1));
        long unitMillis = switch (matcher.group(2)) {
            case "s" -> 1_000L;
            case "m" -> 60_000L;
            case "h" -> 3_600_000L;
            case "d" -> 86_400_000L;
            default -> throw new IllegalArgumentException(messages.getColored("audit.format.unknown_unit"));
        };
        return System.currentTimeMillis() - amount * unitMillis;
    }

    private static String serialize(ItemStack stack, RegistryAccess registries) {
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        return ItemStack.CODEC.encodeStart(ops, stack)
                .result()
                .map(JsonElement::toString)
                .orElse(null);
    }

    private static ItemStack deserialize(String json, RegistryAccess registries) {
        if (json == null || json.isBlank()) {
            return ItemStack.EMPTY;
        }
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        return ItemStack.CODEC.parse(ops, JsonParser.parseString(json))
                .result()
                .orElse(ItemStack.EMPTY);
    }

    private static String describe(ContainerSnapshot snapshot) {
        if (snapshot == null) {
            return "missing";
        }
        List<String> items = new ArrayList<>();
        for (String slot : snapshot.slots()) {
            if (slot != null) {
                items.add(slot);
            }
        }
        return items.isEmpty() ? "empty" : cap(String.join("; ", items), MAX_TEXT / 2);
    }

    private static String cap(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}