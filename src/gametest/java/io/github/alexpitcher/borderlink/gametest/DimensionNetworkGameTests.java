package io.github.alexpitcher.borderlink.gametest;

import io.github.alexpitcher.borderlink.Blocks;
import io.github.alexpitcher.borderlink.Init;
import io.github.alexpitcher.borderlink.admin.AutoCheckpoints;
import io.github.alexpitcher.borderlink.admin.BmsService;
import io.github.alexpitcher.borderlink.admin.ConsoleService;
import io.github.alexpitcher.borderlink.admin.DashboardService;
import io.github.alexpitcher.borderlink.admin.EquipmentSync;
import io.github.alexpitcher.borderlink.admin.GateBindingPlanner;
import io.github.alexpitcher.borderlink.admin.NetworkScope;
import io.github.alexpitcher.borderlink.admin.PassengerApi;
import io.github.alexpitcher.borderlink.admin.TerritoryService;
import io.github.alexpitcher.borderlink.block.BlockEntityGateReader;
import io.github.alexpitcher.borderlink.block.BlockGateDoor;
import io.github.alexpitcher.borderlink.block.BlockGateReader;
import io.github.alexpitcher.borderlink.block.DoorPhase;
import io.github.alexpitcher.borderlink.core.bms.BmsRequest;
import io.github.alexpitcher.borderlink.core.bms.BmsResponse;
import io.github.alexpitcher.borderlink.core.border.EventQuery;
import io.github.alexpitcher.borderlink.core.border.Outcome;
import io.github.alexpitcher.borderlink.core.border.Scope;
import io.github.alexpitcher.borderlink.core.dashboard.Request;
import io.github.alexpitcher.borderlink.core.gate.GatePhase;
import io.github.alexpitcher.borderlink.core.model.Country;
import io.github.alexpitcher.borderlink.core.model.EntryPolicy;
import io.github.alexpitcher.borderlink.core.preset.PresetCatalog;
import io.github.alexpitcher.borderlink.core.registry.Issuance;
import io.github.alexpitcher.borderlink.core.territory.Direction;
import io.github.alexpitcher.borderlink.core.territory.Edit;
import io.github.alexpitcher.borderlink.core.territory.GateSetting;
import io.github.alexpitcher.borderlink.core.territory.LaneMode;
import io.github.alexpitcher.borderlink.core.territory.Rect;
import io.github.alexpitcher.borderlink.item.ItemPassport;
import io.github.alexpitcher.borderlink.persist.BorderLinkData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Real two-dimension session (#147): independent Overworld and Nether networks, live dimension switch, Nether chamber gate
 * enforcement (refused as OTHER_NETWORK by default, admitted when enabled), command scoping, and save/reload persistence.
 */
@PrefixGameTestTemplate(false)
@GameTestHolder(Init.MOD_ID)
public class DimensionNetworkGameTests {

    private static ServerPlayer mockPlayerIn(ServerLevel level, com.mojang.authlib.GameProfile profile, Vec3 pos) {
        var server = level.getServer();
        ServerPlayer sp = new ServerPlayer(server, level, profile);
        var conn = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(conn);
        sp.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(server, conn, sp);
        sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        sp.moveTo(pos.x, pos.y, pos.z);
        level.addNewPlayer(sp);
        return sp;
    }

    private static final String OW = "minecraft:overworld";
    private static final String NETHER = "minecraft:the_nether";
    private static final int NX = 3200, NY = 72, NZ = 3200;

    /** What a failure needs to be diagnosed from a CI log alone: where the reader is, what it last said, both doors, the switch and the ledger rows for this player. */
    private static String describe(BorderLinkData data, ServerLevel nether, BlockEntityGateReader reader, BlockPos entryPos, BlockPos exitPos, UUID player, long tick) {
        String cpId = AutoCheckpoints.idFor(reader.equipmentId());
        var rows = data.ledger().query(Scope.ALL, EventQuery.all(0, 20)).rows().stream()
                .filter(e -> cpId.equals(e.checkpointId()) && player.equals(e.playerId()))
                .map(e -> e.outcome() + "/" + e.reason()).toList();
        return "test tick " + tick + ", reader phase " + reader.phase() + ", status " + reader.machineForTests().statusKey()
                + ", entry door " + nether.getBlockState(entryPos).getValue(BlockGateDoor.PHASE) + ", exit door " + nether.getBlockState(exitPos).getValue(BlockGateDoor.PHASE)
                + ", passportsAcrossDimensions " + data.passportsAcrossDimensions() + ", ledger rows " + rows;
    }

    @GameTest(template = "empty", batch = "dimensionNetworks", timeoutTicks = 700)
    public static void overworldAndNetherNetworksStayIsolatedAcrossTravelCommandsAndReload(GameTestHelper h) {
        ServerLevel overworld = h.getLevel();
        ServerLevel nether = overworld.getServer().getLevel(Level.NETHER);
        if (nether == null) { h.fail("Nether level unavailable"); return; }

        BorderLinkData data = BorderLinkData.get(overworld.getServer());
        boolean priorSwitch = data.passportsAcrossDimensions();
        var op = new TerritoryService.Actor(UUID.randomUUID(), "DimOp", true);
        PresetCatalog emptyPresets = PresetCatalog.builder().build();

        // Create one country in Overworld and two in Nether via DashboardService.
        DashboardService.handle(data, emptyPresets, op, OW,
                new Request.SaveCountry("", new Country("x:tmp", "AlbionTest", "Albionian", "ALB", 90, true, EntryPolicy.open())),
                System.currentTimeMillis(), id -> Optional.empty());
        DashboardService.handle(data, emptyPresets, op, NETHER,
                new Request.SaveCountry("", new Country("x:tmp", "CinderState", "Cinderan", "CND", 90, true, EntryPolicy.open())),
                System.currentTimeMillis(), id -> Optional.empty());
        DashboardService.handle(data, emptyPresets, op, NETHER,
                new Request.SaveCountry("", new Country("x:tmp", "BasaltReach", "Basaltic", "BSL", 90, true, EntryPolicy.open())),
                System.currentTimeMillis(), id -> Optional.empty());

        String owCountry = "borderlink_custom:albiontest";
        String netherFrom = "borderlink_custom:cinderstate";
        String netherTo = "borderlink_custom:basaltreach";

        if (NetworkScope.inDimension(data, NETHER, owCountry) || NetworkScope.inDimension(data, OW, netherFrom)) {
            h.fail("unplaced dashboard countries leaked across dimensions");
            return;
        }

        BlockPos owAnchor = h.absolutePos(new BlockPos(2, 2, 2));
        DashboardService.handle(data, emptyPresets, op, OW, new Request.ApplyEdits(data.territory().map().revision(),
                List.of(new Edit.Add(owCountry, OW, new Rect(owAnchor.getX() - 8, owAnchor.getZ() - 8, owAnchor.getX() + 8, owAnchor.getZ() + 8)))),
                System.currentTimeMillis(), id -> Optional.empty());
        DashboardService.handle(data, emptyPresets, op, NETHER, new Request.ApplyEdits(data.territory().map().revision(),
                List.of(
                        new Edit.Add(netherFrom, NETHER, new Rect(NX - 16, NZ - 16, NX + 4, NZ + 16)),
                        new Edit.Add(netherTo, NETHER, new Rect(NX + 5, NZ - 16, NX + 32, NZ + 16)))),
                System.currentTimeMillis(), id -> Optional.empty());

        // Prepare a clean sealed volume in the Nether and build an EAST-facing 1-wide chamber-reader lane at (NX, NY, NZ).
        ChunkPos nChunk = new ChunkPos(new BlockPos(NX, NY, NZ));
        nether.setChunkForced(nChunk.x, nChunk.z, true);
        for (int dx = -6; dx <= 8; dx++) {
            for (int dz = -4; dz <= 4; dz++) {
                nether.setBlockAndUpdate(new BlockPos(NX + dx, NY - 1, NZ + dz), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy <= 4; dy++) {
                    nether.setBlockAndUpdate(new BlockPos(NX + dx, NY + dy, NZ + dz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                }
                nether.setBlockAndUpdate(new BlockPos(NX + dx, NY + 5, NZ + dz), net.minecraft.world.level.block.Blocks.BARRIER.defaultBlockState());
            }
        }
        BlockPos entryPos = new BlockPos(NX - 2, NY, NZ);
        BlockPos exitPos = new BlockPos(NX + 1, NY, NZ);
        BlockPos readerPos = new BlockPos(NX + 1, NY, NZ + 1); // right of EAST travel (l = -1 -> +Z), DOORS_LEFT = true
        nether.setBlockAndUpdate(entryPos, Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, net.minecraft.core.Direction.EAST));
        nether.setBlockAndUpdate(exitPos, Blocks.GATE_DOOR.get().defaultBlockState().setValue(BlockGateDoor.FACING, net.minecraft.core.Direction.EAST));
        nether.setBlockAndUpdate(readerPos, Blocks.GATE_READER.get().defaultBlockState()
                .setValue(BlockGateReader.FACING, net.minecraft.core.Direction.EAST)
                .setValue(BlockGateReader.DOORS_LEFT, true)
                .setValue(BlockGateReader.WIDTH, 1));

        var profile = new com.mojang.authlib.GameProfile(UUID.randomUUID(), "DimTraveller");
        ServerPlayer owTraveller = mockPlayerIn(overworld, profile, Vec3.atBottomCenterOf(owAnchor));
        var issued = Issuance.admin(data.passports(), data.definitions().country(owCountry).orElseThrow(),
                profile.getId(), profile.getName(), overworld.getGameTime(), UUID.randomUUID());
        var passportItem = ItemPassport.create(issued.passport(), data.definitions().country(owCountry).orElseThrow());
        owTraveller.setItemInHand(InteractionHand.MAIN_HAND, passportItem.copy());
        data.setPassportsAcrossDimensions(false);

        BlockEntityGateReader netherReader = (BlockEntityGateReader) nether.getBlockEntity(readerPos);
        if (netherReader == null) { h.fail("Nether gate reader missing"); return; }
        ServerPlayer[] netherTraveller = new ServerPlayer[1];

        h.startSequence()
                .thenExecute(() -> {
                    // Register and configure the Nether gate to cross from CinderState into BasaltReach.
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    UUID eqId = netherReader.equipmentId();
                    if (eqId == null) h.fail("Nether gate did not register");
                    var eq = data.territory().equipment().get(eqId).orElseThrow()
                            .withSetting(new GateSetting(Direction.DEPARTURE, netherTo, netherTo, LaneMode.ALL));
                    data.territory().equipment().update(eq);
                    GateBindingPlanner.plan(data, eq, 1, "", false);
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);

                    // Verify Overworld vs Nether command & service isolation before dimension travel.
                    int owListed = overworld.getServer().getCommands().performPrefixedCommand(
                            owTraveller.createCommandSourceStack().withPermission(2), "borderlink country list");
                    if (owListed <= 0 || NetworkScope.inDimension(data, OW, netherTo)) h.fail("Overworld country list leaked Nether country");

                    var owBms = (BmsResponse.Overview) BmsService.handle(data, op, new BmsRequest.Overview(),
                            new BmsService.Env(System.currentTimeMillis(), overworld.getGameTime(), e -> "IDLE", OW));
                    if (owBms.countries().containsKey(netherTo) || !owBms.countries().containsKey(owCountry)) {
                        h.fail("Overworld BMS leaked Nether country: " + owBms.countries());
                    }
                    if (ConsoleService.valid(data, Scope.ALL, OW, "gate:" + eqId)) {
                        h.fail("Overworld console accepted a Nether gate");
                    }

                    // Switch the player into the Nether and verify Nether commands/kiosk see only the Nether network.
                    owTraveller.discard();
                    ServerPlayer nt = mockPlayerIn(nether, profile, new Vec3(NX - 4 + 0.5, NY, NZ + 0.5));
                    nt.setItemInHand(InteractionHand.MAIN_HAND, passportItem.copy());
                    netherTraveller[0] = nt;

                    int netherListed = overworld.getServer().getCommands().performPrefixedCommand(
                            nt.createCommandSourceStack().withLevel(nether).withPermission(2), "borderlink country list");
                    if (netherListed < 2 || NetworkScope.inDimension(data, NETHER, owCountry)) {
                        h.fail("Nether country list leaked Overworld country");
                    }
                    var netherKiosk = PassengerApi.kiosk(new PassengerApi.Ctx(data, profile.getId(), profile.getName(),
                            System.currentTimeMillis(), nether.getGameTime(), netherFrom, NETHER, NX - 4, NZ, true), "k_home", new CompoundTag()).get(0).body();
                    var dests = netherKiosk.getList("destinations", 10);
                    for (int i = 0; i < dests.size(); i++) {
                        if (owCountry.equals(dests.getCompound(i).getString("id"))) h.fail("Nether kiosk listed Overworld destination");
                    }
                })
                .thenWaitUntil(() -> {
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    if (nether.getBlockState(entryPos).getValue(BlockGateDoor.PHASE) != DoorPhase.OPEN) h.fail("Nether entry door not open");
                })
                .thenExecute(() -> netherTraveller[0].moveTo(NX - 1 + 0.5, NY, NZ + 0.5))
                .thenWaitUntil(() -> {
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    if (netherReader.phase() != GatePhase.AWAITING_PASSPORT) h.fail("Nether reader did not await passport: " + netherReader.phase());
                })
                .thenExecute(() -> netherReader.tap(netherTraveller[0]))
                .thenWaitUntil(() -> {
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    if (nether.getBlockState(entryPos).getValue(BlockGateDoor.PHASE) != DoorPhase.OPEN) h.fail("Nether refusal must reopen entrance");
                })
                .thenExecute(() -> {
                    if (nether.getBlockState(exitPos).getValue(BlockGateDoor.PHASE) != DoorPhase.CLOSED) {
                        h.fail("Nether exit opened for an Overworld passport while across-dimensions was off");
                    }
                    String cpId = AutoCheckpoints.idFor(netherReader.equipmentId());
                    var refused = data.ledger().query(Scope.ALL, EventQuery.all(0, 20)).rows().stream()
                            .filter(e -> cpId.equals(e.checkpointId()) && profile.getId().equals(e.playerId())).toList();
                    if (refused.stream().noneMatch(e -> e.outcome() == Outcome.REFUSED && e.reason().toLowerCase(Locale.ROOT).contains("other_network"))) {
                        h.fail("Expected OTHER_NETWORK refusal in Nether ledger, got: " + refused);
                    }

                    // Persist and reload BorderLinkData, verify isolated networks survive restart, then enable across-dimensions.
                    BorderLinkData reloaded = BorderLinkData.load(data.save(new CompoundTag()));
                    if (NetworkScope.inDimension(reloaded, NETHER, owCountry) || !NetworkScope.inDimension(reloaded, NETHER, netherTo)
                            || reloaded.passportsAcrossDimensions()) {
                        h.fail("Reloaded BorderLinkData lost dimension network isolation");
                    }

                    TerritoryService.setPassportsAcrossDimensions(data, op, true, System.currentTimeMillis());
                    netherTraveller[0].moveTo(NX - 4 + 0.5, NY, NZ + 0.5);
                })
                .thenWaitUntil(() -> {
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    if (netherReader.phase() != GatePhase.IDLE) h.fail("Nether reader did not return to IDLE");
                })
                .thenExecute(() -> netherTraveller[0].moveTo(NX - 1 + 0.5, NY, NZ + 0.5))
                .thenWaitUntil(() -> {
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    if (netherReader.phase() != GatePhase.AWAITING_PASSPORT) h.fail("Nether reader did not await passport on retry");
                })
                .thenExecute(() -> netherReader.tap(netherTraveller[0]))
                .thenWaitUntil(() -> {
                    BlockEntityGateReader.serverTick(nether, readerPos, nether.getBlockState(readerPos), netherReader);
                    if (nether.getBlockState(exitPos).getValue(BlockGateDoor.PHASE) != DoorPhase.OPEN) {
                        h.fail("Nether exit did not open once passportsAcrossDimensions was enabled: " + describe(data, nether, netherReader, entryPos, exitPos, profile.getId(), h.getTick()));
                    }
                })
                .thenExecute(() -> {
                    // Restore shared server state so no other GameTest is affected.
                    data.setPassportsAcrossDimensions(priorSwitch);
                    UUID eqId = netherReader.equipmentId();
                    nether.removeBlock(readerPos, false);
                    nether.removeBlock(entryPos, false);
                    nether.removeBlock(exitPos, false);
                    if (eqId != null) EquipmentSync.forget(data, eqId);
                    data.territory().map().removeCountry(owCountry);
                    data.territory().map().removeCountry(netherFrom);
                    data.territory().map().removeCountry(netherTo);
                    data.setDefinitions(data.definitions().withoutCountry(owCountry).withoutCountry(netherFrom).withoutCountry(netherTo));
                    data.clearCountryOrigin(owCountry);
                    data.clearCountryOrigin(netherFrom);
                    data.clearCountryOrigin(netherTo);
                    if (netherTraveller[0] != null) netherTraveller[0].discard();
                    nether.setChunkForced(nChunk.x, nChunk.z, false);
                })
                .thenSucceed();
    }
}
