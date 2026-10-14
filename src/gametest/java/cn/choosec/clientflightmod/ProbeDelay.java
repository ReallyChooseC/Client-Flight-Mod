package cn.choosec.clientflightmod;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;

/** Test-only application of four ticks of latency to actual probe correction packets. */
public final class ProbeDelay implements ClientModInitializer {
    public static final int DELAY_TICKS = 4;
    private static ClientboundPlayerPositionPacket held;
    private static ClientPacketListener listener;
    private static LocalPlayer owner;
    private static int releaseTick;
    private static boolean replaying;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.START_CLIENT_TICK.register(client -> {
            if (held == null) return;
            if (client.player != owner) {
                reset();
                return;
            }
            if (client.player.tickCount < releaseTick) return;
            var packet = held;
            var connection = listener;
            reset();
            replaying = true;
            try {
                connection.handleMovePlayer(packet);
            } finally {
                replaying = false;
            }
        });
    }

    public static boolean intercept(ClientboundPlayerPositionPacket packet, ClientPacketListener connection) {
        var player = Minecraft.getInstance().player;
        if (replaying || !CollisionProbe.matches(packet.change(), packet.relatives(), player)) return false;
        if (held != null) throw new AssertionError("Overlapping probe corrections in latency fixture");
        held = packet;
        listener = connection;
        owner = player;
        releaseTick = player.tickCount + DELAY_TICKS;
        return true;
    }

    public static boolean hasFreshCorrection() {
        return held != null && owner.tickCount <= releaseTick - 3;
    }

    public static void reset() {
        held = null;
        listener = null;
        owner = null;
    }
}
