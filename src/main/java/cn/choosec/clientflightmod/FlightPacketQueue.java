package cn.choosec.clientflightmod;

//#if MC>=12104
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.PendingWriteQueue;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.CommonPacketTypes;
import net.minecraft.network.protocol.game.GamePacketTypes;
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;

import java.nio.channels.ClosedChannelException;
import java.util.Set;
//#endif

/** Holds ordered interactions for one collision probe. */
final class FlightPacketQueue
        //#if MC>=12104
        extends ChannelOutboundHandlerAdapter
        //#endif
{
    //#if MC>=12104
    private static final Set<PacketType<?>> ORDERED = Set.of(
            GamePacketTypes.SERVERBOUND_USE_ITEM_ON, GamePacketTypes.SERVERBOUND_USE_ITEM,
            GamePacketTypes.SERVERBOUND_INTERACT, GamePacketTypes.SERVERBOUND_PLAYER_ACTION,
            GamePacketTypes.SERVERBOUND_PLAYER_INPUT, GamePacketTypes.SERVERBOUND_PLAYER_COMMAND,
            GamePacketTypes.SERVERBOUND_MOVE_PLAYER_ROT, GamePacketTypes.SERVERBOUND_SET_CARRIED_ITEM,
            GamePacketTypes.SERVERBOUND_SET_CREATIVE_MODE_SLOT, GamePacketTypes.SERVERBOUND_BUNDLE_ITEM_SELECTED,
            GamePacketTypes.SERVERBOUND_CONTAINER_CLICK,
            GamePacketTypes.SERVERBOUND_CONTAINER_BUTTON_CLICK, GamePacketTypes.SERVERBOUND_CONTAINER_CLOSE,
            GamePacketTypes.SERVERBOUND_CONTAINER_SLOT_STATE_CHANGED, CommonPacketTypes.SERVERBOUND_CUSTOM_PAYLOAD
    );

    private final Channel channel;
    private ServerboundMovePlayerPacket lastLook;
    private PendingWriteQueue writes;

    private FlightPacketQueue(Channel channel, ServerboundMovePlayerPacket initialLook) {
        this.channel = channel;
        this.lastLook = initialLook;
    }

    static FlightPacketQueue open(Channel channel, ServerboundMovePlayerPacket initialLook) {
        var queue = new FlightPacketQueue(channel, initialLook);
        // Direct channel writes can select their outbound handler before reaching the event loop.
        channel.pipeline().addLast(queue);
        return queue;
    }

    void finish(boolean replay) {
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().context(this) == null) return;
            boolean flush = replay && channel.isActive() && writes != null;
            if (flush) writes.removeAndWriteAll();
            channel.pipeline().remove(this);
            if (flush) channel.flush();
        });
    }

    @Override
    public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
        if (message instanceof ServerboundConfigurationAcknowledgedPacket) {
            context.pipeline().remove(this);
        } else if (writes == null) {
            if (message instanceof ServerboundMovePlayerPacket move && move.hasRotation()) lastLook = move;
            if (message instanceof ServerboundUseItemOnPacket) {
                // The acknowledgement carries the latest view, which can differ from the first click.
                writes = new PendingWriteQueue(context);
                writes.add(rotation(lastLook), context.voidPromise());
                writes.add(message, promise);
                return;
            }
        } else if (message instanceof ServerboundMovePlayerPacket.PosRot move) {
            // Send positions immediately and retain their rotation in placement order.
            writes.add(rotation(move), context.voidPromise());
        } else if (message instanceof Packet<?> packet && ordered(packet.type())) {
            writes.add(packet, promise);
            return;
        }
        context.write(message, promise);
    }

    private static boolean ordered(PacketType<?> type) {
        // 1.21.2–1.21.3 use pick_item. 1.21.4 split it into block and entity packets.
        return ORDERED.contains(type) || type.id().getPath().startsWith("pick_item");
    }

    private static ServerboundMovePlayerPacket.Rot rotation(ServerboundMovePlayerPacket move) {
        return new ServerboundMovePlayerPacket.Rot(move.getYRot(0), move.getXRot(0),
                move.isOnGround(), move.horizontalCollision());
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext context) {
        if (writes != null && !writes.isEmpty()) writes.removeAndFailAll(new ClosedChannelException());
    }
    //#endif
}
