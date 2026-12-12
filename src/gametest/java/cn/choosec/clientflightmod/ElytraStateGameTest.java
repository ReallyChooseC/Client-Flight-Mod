package cn.choosec.clientflightmod;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

/** Runs against the actual client and integrated server, using jump key input. */
public final class ElytraStateGameTest implements FabricClientGameTest {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        System.out.println("ELYTRA_TEST PASS: " + message);
    }

    @Override
    public void runTest(ClientGameTestContext context) {
        boolean originalNofall = ClientFlightMod.nofallToggle;
        boolean originalElytra = ClientFlightMod.elytraToggle;
        try {
            for (String mode : new String[] {"survival", "creative"}) {
                for (boolean enhanced : new boolean[] {false, true}) {
                    checkDisableFlight(context, mode, enhanced);
                    checkDoubleJump(context, mode, enhanced);
                }
            }
        } finally {
            context.runOnClient(client -> {
                ClientFlightMod.nofallToggle = originalNofall;
                ClientFlightMod.elytraToggle = originalElytra;
            });
        }
        System.out.println("ELYTRA_TEST COMPLETE: eight scenarios");
    }

    private void checkDisableFlight(ClientGameTestContext context, String mode, boolean enhanced) {
        String label = mode + " enhanced=" + enhanced;
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            var connection = world.getConnection();
            connection.waitForChunksDownload();
            server.runCommand("gamemode " + mode + " @a");
            server.runCommand("item replace entity @a armor.chest with minecraft:elytra");
            server.runCommand("tp @a 0 160 0");
            context.waitTicks(5);
            connection.waitForClientboundPackets();
            context.runOnClient(client -> {
                ClientFlightMod.nofallToggle = false;
                ClientFlightMod.elytraToggle = enhanced;
                if (!client.player.getAbilities().mayfly) Flight.toggleFlight();
                client.player.getAbilities().flying = true;
                client.player.onUpdateAbilities();
            });
            context.waitTicks(3);
            connection.waitForServerboundPackets();
            check(server.computeOnServer(s -> connection.getServerPlayer().getAbilities().flying)
                    == mode.equals("creative"), label + " server flight permission respected");

            context.runOnClient(client -> Flight.toggleFlight());
            context.waitTicks(3);
            connection.waitForServerboundPackets();
            check(context.computeOnClient(client -> !client.player.getAbilities().flying
                    && !client.player.getAbilities().mayfly), label + " client flight disabled");
            check(!server.computeOnServer(s -> connection.getServerPlayer().getAbilities().flying),
                    label + " server flight disabled");
            context.getInput().holdKeyFor(options -> options.keyJump, 1);
            context.waitTicks(8);
            connection.waitForServerboundPackets();
            connection.waitForClientboundPackets();
            check(context.computeOnClient(client -> client.player.isFallFlying()),
                    label + " jump deploys elytra after disabling flight");
            check(server.computeOnServer(s -> connection.getServerPlayer().isFallFlying()),
                    label + " server confirms deployed elytra");
        }
    }

    private void checkDoubleJump(ClientGameTestContext context, String mode, boolean enhanced) {
        String label = mode + " enhanced=" + enhanced;
        try (var world = context.worldBuilder().create()) {
            var server = world.getServer();
            var connection = world.getConnection();
            var input = context.getInput();
            connection.waitForChunksDownload();
            server.runCommand("gamemode " + mode + " @a");
            server.runCommand("item replace entity @a armor.chest with minecraft:elytra");
            server.runCommand("tp @a 0 160 0");
            context.waitTicks(5);
            connection.waitForClientboundPackets();
            context.runOnClient(client -> {
                ClientFlightMod.nofallToggle = false;
                ClientFlightMod.elytraToggle = enhanced;
                if (!client.player.getAbilities().mayfly) Flight.toggleFlight();
            });
            input.holdKeyFor(options -> options.keyJump, 1);
            context.waitTicks(12);
            connection.waitForServerboundPackets();
            connection.waitForClientboundPackets();
            check(context.computeOnClient(client -> client.player.isFallFlying()
                    && !client.player.getAbilities().flying), label + " starts in elytra glide");

            input.holdKeyFor(options -> options.keyJump, 1);
            context.waitTicks(1);
            input.holdKeyFor(options -> options.keyJump, 1);
            context.waitTicks(8);
            connection.waitForServerboundPackets();
            connection.waitForClientboundPackets();
            check(context.computeOnClient(client -> client.player.getAbilities().flying
                    && !client.player.isFallFlying()), label + " double-jump switches to upright flight");
            check(context.computeOnClient(client -> client.player.getPose()
                    == net.minecraft.world.entity.Pose.STANDING), label + " upright standing pose");
            check(server.computeOnServer(s -> connection.getServerPlayer().getAbilities().flying)
                    == mode.equals("creative"), label + " does not grant server flight in survival");
            double beforeY = context.computeOnClient(client -> client.player.getY());
            input.holdKeyFor(options -> options.keyJump, 8);
            context.waitTicks(5);
            check(context.computeOnClient(client -> client.player.getY()) > beforeY + 0.5,
                    label + " upright flight ascends");
            context.waitTicks(15);
            check(context.computeOnClient(client -> client.player.getAbilities().flying
                    && !client.player.isFallFlying()), label + " upright flight remains active");
            context.runOnClient(client -> Flight.toggleFlight());
            context.waitTicks(3);
            input.holdKeyFor(options -> options.keyJump, 1);
            context.waitTicks(8);
            connection.waitForServerboundPackets();
            connection.waitForClientboundPackets();
            check(context.computeOnClient(client -> client.player.isFallFlying()),
                    label + " can return to elytra after upright flight");
        }
    }
}
