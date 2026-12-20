package dev.pi.module.claims;

import dev.pi.api.PiLogger;
import dev.pi.api.claim.ClaimProvider;
import dev.pi.api.event.PiClaimActionEvent;
import dev.pi.api.storage.AsyncWrites;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

public final class ClaimsService implements ClaimProvider {

    private final ClaimsStore store;
    private final PiLogger logger;
    private final Map<String, Claim> claims = new ConcurrentHashMap<>();
    private final Map<Long, Set<UUID>> trust = new ConcurrentHashMap<>();
    private final AtomicLong nextId = new AtomicLong();

    private volatile ClaimsSettings settings;
    private volatile boolean enabled;

    public ClaimsService(ClaimsSettings settings, ClaimsStore store, PiLogger logger) {
        this.settings = settings;
        this.store = store;
        this.logger = logger;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void updateSettings(ClaimsSettings settings) {
        this.settings = settings;
    }

    public ClaimsSettings settings() {
        return settings;
    }

    public void load(List<ClaimsStore.ClaimRow> rows, Map<Long, Set<UUID>> trusts) {
        claims.clear();
        trust.clear();
        long maxId = 0L;
        for (ClaimsStore.ClaimRow row : rows) {
            maxId = Math.max(maxId, row.id());
            claims.put(key(row.world(), row.chunkX(), row.chunkZ()),
                    new Claim(row.id(), row.owner(), row.world(), row.chunkX(), row.chunkZ(),
                            Map.copyOf(row.flags())));
        }
        nextId.set(maxId);
        trusts.forEach((id, players) -> trust.put(id, ConcurrentHashMap.newKeySet()));
        trusts.forEach((id, players) -> trust.get(id).addAll(players));
    }

    public void clear() {
        claims.clear();
        trust.clear();
    }

    @Override
    public boolean isAvailable() {
        return enabled;
    }

    @Override
    public String providerId() {
        return "internal";
    }

    @Override
    public Optional<ClaimInfo> claimAt(String world, int chunkX, int chunkZ) {
        Claim claim = claims.get(key(world, chunkX, chunkZ));
        if (claim == null) {
            return Optional.empty();
        }
        Set<UUID> trusted = trust.get(claim.id());
        return Optional.of(new ClaimInfo(claim.owner(),
                trusted == null ? Set.of() : Set.copyOf(trusted),
                claim.flags(), "internal"));
    }

    @Override
    public boolean isAllowed(UUID player, ClaimAction action, String world, BlockPos pos) {
        if (!enabled) {
            return true;
        }
        int chunkX = Math.floorDiv(pos.getX(), 16);
        int chunkZ = Math.floorDiv(pos.getZ(), 16);
        Claim claim = claims.get(key(world, chunkX, chunkZ));
        if (claim == null) {
            return true;
        }
        ClaimInfo info = new ClaimInfo(claim.owner(),
                Set.copyOf(trust.getOrDefault(claim.id(), Set.of())),
                claim.flags(), "internal");
        if (player != null) {
            PiClaimActionEvent event = new PiClaimActionEvent(player, action, world, pos, info);
            NeoForge.EVENT_BUS.post(event);
            if (event.isCanceled()) {
                return false;
            }
        }
        if (player != null && (claim.owner().equals(player)
                || trust.getOrDefault(claim.id(), Set.of()).contains(player))) {
            return true;
        }
        String flag = actionFlag(action);
        String value = claim.flags().getOrDefault(flag,
                settings.defaultFlags().getOrDefault(flag, "allow"));
        return "allow".equalsIgnoreCase(value);
    }

    @Override
    public int count(UUID player) {
        int count = 0;
        for (Claim claim : claims.values()) {
            if (claim.owner().equals(player)) {
                count++;
            }
        }
        return count;
    }

    @Override
    public List<ClaimCount> top(int limit) {
        Map<UUID, Integer> counts = new HashMap<>();
        for (Claim claim : claims.values()) {
            counts.merge(claim.owner(), 1, Integer::sum);
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<UUID, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(Math.max(1, limit))
                .map(entry -> new ClaimCount(entry.getKey(), entry.getValue()))
                .toList();
    }

    public CreateResult create(UUID owner, String world, int chunkX, int chunkZ) {
        if (claims.containsKey(key(world, chunkX, chunkZ))) {
            return CreateResult.ALREADY_CLAIMED;
        }
        if (count(owner) >= settings.maxClaims()) {
            return CreateResult.LIMIT_REACHED;
        }
        Map<String, String> flags = new HashMap<>(settings.defaultFlags());
        long id = nextId.incrementAndGet();
        claims.put(key(world, chunkX, chunkZ),
                new Claim(id, owner, world, chunkX, chunkZ, Map.copyOf(flags)));
        persist("claim insert " + id,
                () -> store.insertClaim(id, owner, world, chunkX, chunkZ, Map.copyOf(flags)));
        return CreateResult.SUCCESS;
    }

    public boolean delete(Claim claim) {
        claims.remove(key(claim.world(), claim.chunkX(), claim.chunkZ()));
        trust.remove(claim.id());
        persist("claim delete " + claim.id(), () -> store.deleteClaim(claim.id()));
        return true;
    }

    public boolean addTrust(Claim claim, UUID player) {
        trust.computeIfAbsent(claim.id(), ignored -> ConcurrentHashMap.newKeySet()).add(player);
        persist("claim trust add " + claim.id(), () -> store.addTrust(claim.id(), player));
        return true;
    }

    public boolean removeTrust(Claim claim, UUID player) {
        Set<UUID> players = trust.get(claim.id());
        if (players != null) {
            players.remove(player);
        }
        persist("claim trust remove " + claim.id(), () -> store.removeTrust(claim.id(), player));
        return true;
    }

    public boolean setFlag(Claim claim, String flag, String value) {
        Map<String, String> flags = new HashMap<>(claim.flags());
        flags.put(flag, value);
        Map<String, String> snapshot = Map.copyOf(flags);
        claims.put(key(claim.world(), claim.chunkX(), claim.chunkZ()),
                new Claim(claim.id(), claim.owner(), claim.world(), claim.chunkX(), claim.chunkZ(),
                        snapshot));
        persist("claim flag set " + claim.id(), () -> store.setFlags(claim.id(), snapshot));
        return true;
    }

    private void persist(String description, Supplier<CompletableFuture<Void>> write) {
        AsyncWrites.submit(logger, description, write);
    }

    public Optional<Claim> claim(String world, int chunkX, int chunkZ) {
        return Optional.ofNullable(claims.get(key(world, chunkX, chunkZ)));
    }

    public List<Claim> claimsByOwner(UUID owner) {
        List<Claim> result = new ArrayList<>();
        for (Claim claim : claims.values()) {
            if (claim.owner().equals(owner)) {
                result.add(claim);
            }
        }
        result.sort(Comparator.comparing(Claim::world)
                .thenComparingInt(Claim::chunkX).thenComparingInt(Claim::chunkZ));
        return result;
    }

    public List<Claim> allClaims() {
        List<Claim> result = new ArrayList<>(claims.values());
        result.sort(Comparator.comparing(Claim::owner)
                .thenComparing(Claim::world)
                .thenComparingInt(Claim::chunkX).thenComparingInt(Claim::chunkZ));
        return result;
    }

    private static String key(String world, int chunkX, int chunkZ) {
        return world + "," + chunkX + "," + chunkZ;
    }

    private static String actionFlag(ClaimAction action) {
        return switch (action) {
            case BUILD -> "build";
            case BREAK -> "break";
            case INTERACT -> "interact";
            case PVP -> "pvp";
            case EXPLOSION -> "explosion";
            case ENTRY -> "entry";
            case ITEM_PICKUP -> "item_pickup";
        };
    }

    public enum CreateResult {
        SUCCESS,
        ALREADY_CLAIMED,
        LIMIT_REACHED,
        ERROR
    }

    public record Claim(long id, UUID owner, String world, int chunkX, int chunkZ,
                        Map<String, String> flags) {
    }
}