package cn.choosec.clientflightmod;

import cn.choosec.clientflightmod.mixin.ConnectionChannelAccessor;
import com.google.gson.GsonBuilder;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

public class FlightPlacementGameTest implements FabricClientGameTest {
    public static volatile int interactions;
    public static volatile int pendingInteractions;
    public static volatile int buildLimitMessages;
    public static volatile int maxInteractionsPerServerTick;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        System.out.println("FLIGHT_TEST PASS: " + message);
    }

    private static int probeSequence() {
        try {
            var field = CollisionProbe.class.getDeclaredField("sequence");
            field.setAccessible(true);
            return field.getInt(null);
        } catch (ReflectiveOperationException exception) {
            throw new RuntimeException(exception);
        }
    }

    private static BlockHitResult hitNorthFace(BlockPos target) {
        return new BlockHitResult(Vec3.atCenterOf(target).add(0, 0, -0.5), Direction.NORTH, target, false);
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        String variant = System.getProperty("flight.test.variant", "current");
        boolean negative = Boolean.getBoolean("flight.test.negative");
        var results = new ArrayList<Map<String, Object>>();
        for (int repeat = 1; repeat <= Integer.getInteger("flight.test.repeats", 1); repeat++) {
            interactions = pendingInteractions = buildLimitMessages = maxInteractionsPerServerTick = 0;
            context.runOnClient(client -> ProbeDelay.reset());
            System.out.println("FLIGHT_TEST RUN variant=" + variant + " repeat=" + repeat);
            var result = runScenario(context, negative);
            result.put("variant", variant);
            result.put("repeat", repeat);
            result.put("correctionDelayTicks", ProbeDelay.DELAY_TICKS);
            results.add(result);
            try {
                Files.writeString(Path.of("flight-test-results.json"), new GsonBuilder().setPrettyPrinting().create().toJson(results));
            } catch (java.io.IOException exception) {
                throw new RuntimeException(exception);
            }
        }
    }

    private Map<String, Object> runScenario(ClientGameTestContext context, boolean negative) {
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            var connection = world.getConnection();
            var input = context.getInput();
            connection.waitForChunksDownload();
            server.runCommand("fill -32 64 -32 32 64 32 minecraft:stone");
            server.runCommand("fill -24 65 3 24 72 3 minecraft:stone");
            server.runCommand("gamemode survival @a");
            server.runCommand("give @a minecraft:gold_block 64");
            server.runCommand("tp @a 0.5 65 0.5 0 0");
            context.waitTicks(10);
            connection.waitForClientboundPackets();
            context.runOnClient(client -> Flight.toggleFlight());
            input.holdKeyFor(options -> options.keyJump, 1);
            context.waitTicks(1);
            input.holdKeyFor(options -> options.keyJump, 5);
            context.waitTicks(8);
            System.out.println("FLIGHT_TEST takeoff=" + context.computeOnClient(client ->
                    "pos=" + client.player.position() + " mayfly=" + client.player.getAbilities().mayfly
                            + " flying=" + client.player.getAbilities().flying + " onGround=" + client.player.onGround()));
            check(context.computeOnClient(client -> Flight.isClientFlying(client.player)),
                    "double-jump enters client-only survival flight");
            check(server.computeOnServer(s -> !connection.getServerPlayer().getAbilities().mayfly),
                    "server has not granted creative flight");
            double hoverY = context.computeOnClient(client -> client.player.getY());
            System.out.println("FLIGHT_TEST hoverY=" + hoverY);
            int probesBefore = context.computeOnClient(client -> probeSequence());

            // One complete press/release, never retried by the test.
            var target = new BlockPos(0, context.computeOnClient(client -> (int) client.player.getEyeY()), 3);
            var singlePlacement = target.north();
            input.lookAt(target);
            context.waitTicks(2);
            // Ensure the same adverse packet ordering in every experiment, including the control.
            context.waitFor(client -> ProbeDelay.hasFreshCorrection());
            input.pressKey(options -> options.keyUse);
            context.waitTicks(12);
            connection.waitForServerboundPackets();
            boolean singlePlaced = server.computeOnServer(s -> connection.getServerLevel().getBlockState(singlePlacement).is(Blocks.GOLD_BLOCK));
            if (!negative) check(singlePlaced, "single click survives server acknowledgement");
            context.waitTicks(20);
            boolean singlePersisted = context.computeOnClient(client -> client.level.getBlockState(singlePlacement).is(Blocks.GOLD_BLOCK));
            if (!negative) check(singlePersisted, "single-click block does not roll back");
            context.takeScreenshot("flight-single-click");

            if (!negative) {
                var directTarget = target.west();
                var stairsTarget = target.east();
                var diamondTarget = stairsTarget.east();
                server.runCommand("item replace entity @a hotbar.1 with minecraft:birch_stairs 16");
                server.runCommand("item replace entity @a hotbar.2 with minecraft:oak_stairs 16");
                server.runCommand("item replace entity @a hotbar.3 with minecraft:diamond_block 16");
                connection.waitForClientboundPackets();
                int beforeBatch = interactions;
                context.waitFor(client -> {
                    if (!ProbeDelay.hasFreshCorrection()) return false;
                    client.player.getInventory().setSelectedSlot(1);
                    client.gameMode.useItemOn(client.player, InteractionHand.MAIN_HAND, hitNorthFace(directTarget));
                    var channel = ((ConnectionChannelAccessor) client.getConnection().getConnection()).clientFlightMod$getChannel();
                    channel.writeAndFlush(new ServerboundMovePlayerPacket.Rot(90, 0, false, false));
                    channel.writeAndFlush(new ServerboundSetCarriedItemPacket(2));
                    channel.writeAndFlush(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hitNorthFace(stairsTarget), 0));
                    channel.writeAndFlush(new ServerboundMovePlayerPacket.Rot(0, 0, false, false));
                    channel.writeAndFlush(new ServerboundSetCarriedItemPacket(3));
                    channel.writeAndFlush(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND, hitNorthFace(diamondTarget), 0));
                    channel.writeAndFlush(new ServerboundSetCarriedItemPacket(1));
                    // Turn before the acknowledgement. The first placement must keep its original look.
                    client.player.setYRot(180);
                    return true;
                });
                context.waitTicks(12);
                connection.waitForServerboundPackets();
                connection.waitForClientboundPackets();
                check(interactions - beforeBatch == 3, "each placement in the batch was sent exactly once");
                check(server.computeOnServer(s -> {
                    var level = connection.getServerLevel();
                    var first = level.getBlockState(directTarget.north());
                    var stairs = level.getBlockState(stairsTarget.north());
                    return first.is(Blocks.BIRCH_STAIRS) && first.getValue(StairBlock.FACING) == Direction.SOUTH
                            && stairs.is(Blocks.OAK_STAIRS) && stairs.getValue(StairBlock.FACING) == Direction.WEST
                            && level.getBlockState(diamondTarget.north()).is(Blocks.DIAMOND_BLOCK);
                }), "direct game-mode and raw packet placement preserve slot and look order");
                check(maxInteractionsPerServerTick >= 2,
                        "the server processed multiple placements in one tick: " + maxInteractionsPerServerTick);
                check(context.computeOnClient(client -> client.level.getBlockState(directTarget.north()).is(Blocks.BIRCH_STAIRS)
                        && client.level.getBlockState(stairsTarget.north()).is(Blocks.OAK_STAIRS)
                        && client.level.getBlockState(diamondTarget.north()).is(Blocks.DIAMOND_BLOCK)),
                        "direct and raw placements agree on the client");
                context.runOnClient(client -> client.player.getInventory().setSelectedSlot(0));
            }

            // Hold right-click while strafing along a wall; vanilla handles all repeat clicks.
            input.lookAt(0, 0);
            input.holdKey(options -> options.keyUse);
            input.holdKey(options -> options.keyRight);
            context.waitTicks(40);
            input.releaseKey(options -> options.keyUse);
            input.releaseKey(options -> options.keyRight);
            context.waitTicks(20);
            connection.waitForServerboundPackets();
            connection.waitForClientboundPackets();
            int placed = server.computeOnServer(s -> {
                int count = 0;
                for (var pos : BlockPos.betweenClosed(-24, 65, 2, 24, 72, 2)) {
                    if (connection.getServerLevel().getBlockState(pos).is(Blocks.GOLD_BLOCK)) count++;
                }
                return count - (singlePlaced ? 1 : 0);
            });
            int clientPlaced = context.computeOnClient(client -> {
                int count = 0;
                for (var pos : BlockPos.betweenClosed(-24, 65, 2, 24, 72, 2)) {
                    if (client.level.getBlockState(pos).is(Blocks.GOLD_BLOCK)) count++;
                }
                return count - (singlePlaced ? 1 : 0);
            });
            System.out.println("FLIGHT_TEST HELD server=" + placed + " client=" + clientPlaced
                    + " pending=" + pendingInteractions + " heightErrors=" + buildLimitMessages);
            // The exact count depends on which moving crosshair targets coincide with
            // packet arrivals. Measure that count; correctness requires repeated placement,
            // client/server agreement and zero invalid interactions, not an arbitrary rate.
            if (!negative) check(placed > 1, "held placement repeatedly persists on server: " + placed + " blocks");
            check(clientPlaced == placed, "held blocks agree between client and server");
            check(context.computeOnClient(client -> Flight.isClientFlying(client.player)), "still flying after held placement");
            double placementDrift = Math.abs(context.computeOnClient(client -> client.player.getY()) - hoverY);
            check(placementDrift < 0.05,
                    "placing and strafing preserve hover height");
            context.takeScreenshot("flight-held-placement");

            // Over 10 seconds of stationary flight, then normal ascent, descent and forward motion.
            context.waitTicks(220);
            check(context.computeOnClient(client -> Flight.isClientFlying(client.player)), "flight remains active for 220 idle ticks");
            double idleDrift = Math.abs(context.computeOnClient(client -> client.player.getY()) - hoverY);
            check(idleDrift < 0.05,
                    "no sinking during sustained flight");
            input.holdKeyFor(options -> options.keyJump, 8);
            context.waitTicks(8);
            double upY = context.computeOnClient(client -> client.player.getY());
            check(upY > hoverY + 1, "ascending works after placement");
            input.holdKeyFor(options -> options.keyShift, 8);
            context.waitTicks(8);
            check(context.computeOnClient(client -> client.player.getY()) < upY - 1, "descending works after placement");
            input.lookAt(180, 0);
            double beforeZ = context.computeOnClient(client -> client.player.getZ());
            input.holdKeyFor(options -> options.keyUp, 10);
            context.waitTicks(8);
            check(context.computeOnClient(client -> client.player.getZ()) < beforeZ - 1, "forward flight works after placement");
            int probes = context.computeOnClient(client -> probeSequence()) - probesBefore;
            check(probes > 5, "collision probes remain active");
            if (negative) {
                check(!singlePlaced && !singlePersisted, "negative control reproduces rejected single placement");
                check(pendingInteractions > 0 && buildLimitMessages > 0, "negative control reproduces erroneous build-height message");
            } else {
                check(pendingInteractions == 0, "no interaction reached server during pending teleport");
                check(buildLimitMessages == 0, "no build-height error emitted");
            }
            context.takeScreenshot("flight-final");
            System.out.println("FLIGHT_TEST COMPLETE interactions=" + interactions + " pending=" + pendingInteractions
                    + " buildLimitMessages=" + buildLimitMessages + " heldBlocks=" + placed
                    + " maxInteractionsPerServerTick=" + maxInteractionsPerServerTick);
            var result = new LinkedHashMap<String, Object>();
            result.put("singlePlaced", singlePlaced);
            result.put("singlePersisted", singlePersisted);
            result.put("heldBlocks", placed);
            result.put("clientHeldBlocks", clientPlaced);
            result.put("interactions", interactions);
            result.put("pendingInteractions", pendingInteractions);
            result.put("buildLimitMessages", buildLimitMessages);
            result.put("maxInteractionsPerServerTick", maxInteractionsPerServerTick);
            result.put("placementHeightDrift", placementDrift);
            result.put("idleHeightDrift", idleDrift);
            result.put("probes", probes);
            result.put("flightChecksPassed", true);
            return result;
        }
    }
}
