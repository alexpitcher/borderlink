package io.github.alexpitcher.borderlink.admin;

import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.api.event.BorderEventRecordedEvent;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.ConsoleDesk;
import io.github.alexpitcher.borderlink.config.BorderLinkConfig;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.*;
import io.github.alexpitcher.borderlink.core.security.SecurityAlarm;
import io.github.alexpitcher.borderlink.core.territory.Equipment;
import io.github.alexpitcher.borderlink.net.BorderLinkNet;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import io.github.alexpitcher.console.ConsoleProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

import java.util.*;
import java.util.function.Predicate;

/** One private subscription, discarded with the mount. Never put view data in a chunk update. */
@Mod.EventBusSubscriber(modid = Init.MOD_ID)
public final class ConsoleService implements ConsoleProvider {
    private static long revision;
    private final ConsoleDesk desk;
    private final Set<String> targets;
    private long seen = -1, last, window, confirmUntil;
    private int requests, page, gatePage, filter, incident;
    private UUID selectedGate, selectedEvent, confirmGate;
    private String confirm = "";
    private boolean muted, pinned, showQueue;
    private Scope previous = Scope.NONE;
    private CompoundTag sent;

    public ConsoleService(ConsoleDesk desk) {
        this.desk = desk;
        targets = Set.copyOf(Arrays.asList(desk.scope().split(",")));
    }

    @SubscribeEvent
    public static void recorded(BorderEventRecordedEvent e) { revision++; }

    public static String suggest(ServerPlayer player, BlockPos pos) {
        var data = BorderLinkData.get(player.server);
        Scope access = BmsService.scopeOf(Authorization.actor(player));
        String dim = EquipmentSync.dimensionOf(player.serverLevel());
        Set<String> nearby = new HashSet<>();
        for (var e : data.territory().equipment().all()) {
            if (!dim.equals(e.dimension()) || pos.distSqr(new BlockPos(e.x(), e.y(), e.z())) > 32*32) continue;
            var gate = BmsService.gateInfo(data, e, Scope.ALL);
            if (gate == null) continue;
            nearby.add(data.territory().facilities().facilityOf(e.id()).map(f -> "facility:"+f.id())
                    .orElse("checkpoint:"+gate.checkpointId()));
        }
        if (nearby.size() == 1 && valid(data, access, dim, nearby.iterator().next())) return nearby.iterator().next();
        return data.territory().map().countryAt(dim, pos.getX(), pos.getZ()).filter(access::allowsCountry)
                .map(id -> "country:"+id).orElse("");
    }

    public static boolean valid(BorderLinkData data, Scope access, String scope) {
        return valid(data, access, "", scope);
    }

    public static boolean valid(BorderLinkData data, Scope access, String dimension, String scope) {
        if (scope.equals("global")) return access.global();
        String dim = dimension == null ? "" : dimension;
        String[] targets = scope.split(",", -1);
        if (targets.length > 32) return false;
        for (String t : targets) {
            int split = t.indexOf(':');
            if (split < 1) return false;
            String id = t.substring(split+1);
            try {
                boolean ok = switch (t.substring(0, split)) {
                    case "country" -> data.definitions().country(id).isPresent() && access.allowsCountry(id)
                            && (dim.isEmpty() || NetworkScope.inDimension(data, dim, id));
                    case "checkpoint" -> data.definitions().checkpoint(id)
                            .filter(c -> access.allowsCountry(c.authorityCountryId()) && (dim.isEmpty() || NetworkScope.checkpointInDimension(data, dim, c)))
                            .isPresent();
                    case "facility" -> data.territory().facilities().get(UUID.fromString(id))
                            .filter(f -> access.allowsCountry(f.country()) && (dim.isEmpty() || f.dimension().equals(dim)))
                            .isPresent();
                    case "gate" -> data.territory().equipment().get(UUID.fromString(id))
                            .filter(e -> (dim.isEmpty() || e.dimension().equals(dim)) && BmsService.gateInfo(data, e, access) != null)
                            .isPresent();
                    default -> false;
                };
                if (!ok) return false;
            } catch (IllegalArgumentException invalidId) { return false; }
        }
        return true;
    }

    private String deskDimension() {
        return desk.getLevel() instanceof net.minecraft.server.level.ServerLevel sl ? EquipmentSync.dimensionOf(sl) : "";
    }

    private boolean includes(BorderLinkData data, String dim, UUID gate, String authority, String checkpoint) {
        if (!dim.isEmpty()) {
            if (!authority.isEmpty() && !NetworkScope.inDimension(data, dim, authority)) return false;
            if (gate != null) {
                var eq = data.territory().equipment().get(gate).orElse(null);
                if (eq != null && !eq.dimension().equals(dim)) return false;
            }
        }
        if (desk.scope().equals("global")) return true;
        if (targets.contains("country:"+authority) || targets.contains("checkpoint:"+checkpoint)
                || gate != null && targets.contains("gate:"+gate)) return true;
        return data.territory().facilities().facilityOf(gate)
                .filter(f -> targets.contains("facility:"+f.id()) && f.country().equals(authority) && (dim.isEmpty() || f.dimension().equals(dim)))
                .isPresent();
    }

    private boolean canRead(BorderLinkData data, Scope access, String dim) {
        return access.any() && targets.stream().anyMatch(t -> valid(data, access, dim, t));
    }

    private boolean visible(BorderLinkData data, String dim, BorderEvent event) {
        return includes(data, dim, event.equipmentId(), event.authorityCountryId(), event.checkpointId());
    }

    private record Lane(Equipment equipment, String checkpoint, String authority, String label, String phase, String mode) {}

    private List<Lane> lanes(ServerPlayer player, BorderLinkData data, Scope access, String dim) {
        List<Lane> list = new ArrayList<>();
        Scope netAccess = NetworkScope.scopeInDimension(data, access, dim);
        for (Equipment e : data.territory().equipment().all()) {
            if (!dim.isEmpty() && !e.dimension().equals(dim)) continue;
            var gate = BmsService.gateInfo(data, e, netAccess);
            if (gate == null || !includes(data, dim, e.id(), gate.authority(), gate.checkpointId())) continue;
            var dimId = ResourceLocation.tryParse(e.dimension());
            var level = dimId == null ? null : player.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimId));
            var at = new BlockPos(e.x(), e.y(), e.z());
            String phase = "UNLOADED", label = e.id().toString().substring(0, 4);
            if (level != null && level.isLoaded(at)) {
                phase = "STALE";
                if (level.getBlockEntity(at) instanceof BlockEntityGateReader reader && e.id().equals(reader.equipmentId())) {
                    if (!reader.laneLabel().isBlank()) label = reader.laneLabel();
                    phase = reader.phase().name();
                    if (!phase.equals("EMERGENCY") && reader.securityAlarmActive() && BorderLinkConfig.securityPauseAdmissions()) phase = "HOLD";
                }
            }
            String mode = data.bms().resetPending(e.id()) ? "RESET" : data.bms().opsOf(e.id()).name();
            list.add(new Lane(e, gate.checkpointId(), gate.authority(), label, phase, mode));
        }
        list.sort(Comparator.comparing(Lane::label).thenComparing(l -> l.equipment().id()));
        return list;
    }

    public void tick(ServerPlayer player) {
        long now = player.level().getGameTime();
        Scope scope = BmsService.scopeOf(Authorization.actor(player));
        if (!scope.any() || !previous.equals(Scope.NONE) && !previous.equals(scope)) { desk.release(); return; }
        previous = scope;
        if (seen != revision || now-last >= 10 || !confirm.isEmpty() && now > confirmUntil) refresh(player);
    }

    public void handle(ServerPlayer player, String op, UUID target) {
        long now = player.level().getGameTime();
        if (now-window >= 20) { window = now; requests = 0; }
        if (++requests > 15) { player.displayClientMessage(Component.translatable("borderlink.bms.err.too_fast"), true); return; }
        var data = BorderLinkData.get(player.server);
        var actor = Authorization.actor(player);
        Scope access = BmsService.scopeOf(actor);
        String dim = deskDimension();
        Scope netAccess = NetworkScope.scopeInDimension(data, access, dim);
        if (!desk.owns(player) || !canRead(data, access, dim)) { desk.release(); return; }
        if (!op.equals("confirm")) confirm = "";
        switch (op) {
            case "next" -> page++;
            case "prev" -> page = Math.max(0, page-1);
            case "more" -> gatePage++;
            case "back" -> gatePage = Math.max(0, gatePage-1);
            case "queue" -> { showQueue = !showQueue; incident = 0; }
            case "older" -> { pinned = false; selectedEvent = null; incident += showQueue ? 5 : 1; }
            case "newer" -> { pinned = false; selectedEvent = null; incident = Math.max(0, incident-(showQueue ? 5 : 1)); }
            case "all", "approved", "refused", "security" -> {
                filter = List.of("all", "approved", "refused", "security").indexOf(op);
                page = 0;
            }
            case "mute" -> muted = !muted;
            case "cancel" -> { }
            case "event", "ack" -> {
                var e = data.ledger().get(netAccess, target).filter(v -> visible(data, dim, v)).orElse(null);
                if (e == null) { refresh(player); return; }
                if (op.equals("event")) {
                    showQueue = false;
                    pinned = true;
                    selectedEvent = e.id();
                    selectedGate = e.equipmentId();
                } else if (SecurityAlarm.incidentKind(e).isPresent() && data.ledger().acknowledge(e.id())) {
                    showQueue = false;
                    data.territory().audit().add(System.currentTimeMillis(), actor.id(), actor.name(),
                            "Console "+desk.identity()+" acknowledged incident "+e.id(), List.of(e.authorityCountryId()));
                    BorderLinkData.flush(player.server);
                    selectedEvent = e.id();
                    pinned = true;
                    incident = 0;
                    revision++;
                }
            }
            case "gate", "close", "maintenance", "reset", "reopen", "confirm" -> {
                var lane = lanes(player, data, access, dim).stream().filter(l -> l.equipment().id().equals(target)).findFirst().orElse(null);
                if (lane == null) { refresh(player); return; }
                if (op.equals("gate")) {
                    showQueue = false;
                    pinned = true;
                    selectedGate = target;
                    selectedEvent = null;
                } else if (target.equals(selectedGate) && !Set.of("UNLOADED", "STALE").contains(lane.phase())) {
                    if (op.equals("confirm") || op.equals("reopen")) {
                        if (op.equals("confirm") && (confirm.isEmpty() || !target.equals(confirmGate) || now > confirmUntil)) {
                            refresh(player);
                            return;
                        }
                        String action = op.equals("reopen") ? op : confirm;
                        confirm = "";
                        BmsRequest request = switch (action) {
                            case "reset" -> new BmsRequest.Reset(target);
                            case "close" -> new BmsRequest.SetOps(target, BmsState.Ops.CLOSED);
                            case "maintenance" -> new BmsRequest.SetOps(target, BmsState.Ops.MAINTENANCE);
                            case "reopen" -> new BmsRequest.SetOps(target, BmsState.Ops.NORMAL);
                            default -> throw new IllegalStateException(action);
                        };
                        var env = new BmsService.Env(System.currentTimeMillis(), now, e -> BmsSessions.phaseOf(player.server, e), dim);
                        var result = BmsService.handle(data, actor, request, env);
                        if (result instanceof BmsResponse.Ack ack) {
                            if (!ack.ok()) player.displayClientMessage(Component.translatable(ack.key()), true);
                            else if (request instanceof BmsRequest.SetOps set) BorderRecorder.notifyGateState(player.server, data,
                                    data.definitions().checkpoint(lane.checkpoint()).map(c -> c.displayName()).orElse(lane.label()), set.ops(), actor.name(), lane.authority());
                        }
                        revision++;
                    } else { confirm = op; confirmGate = target; confirmUntil = now+160; }
                }
            }
            default -> { Init.LOGGER.warn("Unknown console action: {}", op); return; }
        }
        refresh(player);
    }

    private CompoundTag eventTag(BorderEvent e, BorderLinkData data, Map<UUID, String> labels) {
        CompoundTag t = new CompoundTag();
        t.putUUID("id", e.id());
        t.putString("name", e.playerName());
        t.putString("serial", e.passportSerial());
        t.putLong("time", e.epochMillisUtc());
        t.putString("gate", labels.getOrDefault(e.equipmentId(), "-"));
        t.putString("outcome", e.outcome().name());
        t.putString("reason", e.reason());
        t.putString("kind", SecurityAlarm.incidentKind(e).map(Enum::name).orElse(""));
        t.putBoolean("ack", data.ledger().acknowledged(e.id()));
        return t;
    }

    private void refresh(ServerPlayer player) {
        last = player.level().getGameTime();
        seen = revision;
        var data = BorderLinkData.get(player.server);
        var access = BmsService.scopeOf(Authorization.actor(player));
        String dim = deskDimension();
        Scope netAccess = NetworkScope.scopeInDimension(data, access, dim);
        var view = new CompoundTag();
        if (!desk.owns(player) || !access.any()) { desk.release(); return; }
        if (desk.scope().isEmpty()) { send(player, view); return; }
        if (!canRead(data, access, dim)) { desk.release(); return; }
        var lanes = lanes(player, data, access, dim);
        Map<UUID, String> labels = new HashMap<>();
        for (var l : lanes) labels.put(l.equipment().id(), l.label());
        Predicate<BorderEvent> allowed = e -> visible(data, dim, e);
        Predicate<BorderEvent> pending = allowed.and(e -> SecurityAlarm.incidentKind(e).isPresent() && !data.ledger().acknowledged(e.id()));
        var alerts = data.ledger().query(netAccess, EventQuery.all(incident, 5), pending);
        if (alerts.rows().isEmpty() && incident > 0) {
            incident = 0;
            alerts = data.ledger().query(netAccess, EventQuery.all(0, 5), pending);
        }
        BorderEvent alert = alerts.rows().isEmpty() ? null : alerts.rows().get(0);
        var selected = selectedEvent == null ? null : data.ledger().get(netAccess, selectedEvent).filter(allowed).orElse(null);
        if (selected == null && alert != null && (!pinned || selectedGate == null || selectedGate.equals(alert.equipmentId()))) selected = alert;
        if (selected != null) {
            selectedGate = selected.equipmentId();
            view.put("detail", eventTag(selected, data, labels));
        }
        if (alert != null) {
            view.putUUID("alert", selected != null && pending.test(selected) ? selected.id() : alert.id());
            view.putInt("incident", incident);
        }
        if (showQueue) {
            var queue = new ListTag();
            for (var e : alerts.rows()) queue.add(eventTag(e,data,labels));
            view.put("queue",queue);
        }
        view.putInt("pending", alerts.total());
        if (!labels.containsKey(selectedGate)) selectedGate = selected != null || lanes.isEmpty() ? null : lanes.get(0).equipment().id();
        if (last > confirmUntil || !Objects.equals(confirmGate, selectedGate)) confirm = "";
        view.putString("confirm", confirm);
        view.putString("preset", desk.preset());
        view.putBoolean("muted", muted);
        view.putInt("filter", filter);
        var events = data.ledger().query(netAccess, EventQuery.all(page*7, 7), allowed.and(e -> switch (filter) {
            case 1 -> e.outcome() == Outcome.CLEARED;
            case 2 -> e.outcome() == Outcome.REFUSED;
            case 3 -> SecurityAlarm.incidentKind(e).isPresent();
            default -> true;
        }));
        if (page > 0 && events.rows().isEmpty()) { page = Math.max(0, (events.total()-1)/7); refresh(player); return; }
        view.putInt("page", page);
        view.putInt("total", events.total());
        var rows = new ListTag();
        for (var e : events.rows()) rows.add(eventTag(e, data, labels));
        view.put("rows", rows);
        gatePage = Math.min(gatePage, Math.max(0, (lanes.size()-1)/6));
        var gates = new ListTag();
        for (int i = 0; i < lanes.size(); i++) {
            Lane l = lanes.get(i);
            CompoundTag g = new CompoundTag();
            g.putUUID("id", l.equipment().id());
            g.putString("label", l.label());
            g.putString("phase", l.phase());
            g.putString("mode", l.mode());
            data.territory().facilities().facilityOf(l.equipment().id()).ifPresent(f -> g.putString("facility", f.name()));
            if (i/6 == gatePage) gates.add(g);
            if (l.equipment().id().equals(selectedGate)) {
                view.put("gate", g);
                view.putString("title", data.definitions().checkpoint(l.checkpoint()).map(c -> c.displayName()).orElse(l.label()));
                view.putString("authority",data.definitions().country(l.authority()).map(c -> c.displayName()).orElse(""));
            }
        }
        view.put("lanes", gates);
        send(player, view);
    }

    private void send(ServerPlayer player, CompoundTag view) {
        if (view.equals(sent) && player.getVehicle().tickCount != 10) return;
        sent = view;
        BorderLinkNet.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new BorderLinkNet.ConsoleView(player.getVehicle().getId(), view));
    }
}
