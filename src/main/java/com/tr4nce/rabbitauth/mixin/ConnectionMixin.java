package com.tr4nce.rabbitauth.mixin;

import com.tr4nce.rabbitauth.protection.DeferredLoginPayloads;
import com.tr4nce.rabbitauth.protection.Protection;
import io.netty.channel.ChannelHandlerContext;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.*;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
public abstract class ConnectionMixin implements DeferredLoginPayloads {
    @Unique private static final Set<ResourceLocation> LOGIN_PAYLOAD_IDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("journeymap", "version"),
            ResourceLocation.fromNamespaceAndPath("journeymap", "perm_req"));
    // Only these initialization requests are eligible for replay, one per ID per connection.
    @Unique private final Map<ResourceLocation, ServerboundCustomPayloadPacket> rabbitAuth$loginPayloads = new LinkedHashMap<>();

    @Shadow public abstract PacketListener getPacketListener();
    @Inject(method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",
            at = @At("HEAD"), cancellable = true)
    private void rabbitAuth$inbound(ChannelHandlerContext context, Packet<?> packet, CallbackInfo callback) {
        if (getPacketListener() instanceof ServerGamePacketListenerImpl listener && Protection.locked(listener.player)
                && !Protection.allowInbound(packet)) {
            synchronized (rabbitAuth$loginPayloads) {
                // Authentication may have completed while this packet was arriving.
                if (!Protection.locked(listener.player)) return;
                if (packet instanceof ServerboundCustomPayloadPacket custom) {
                    ResourceLocation id = custom.payload().type().id();
                    if (LOGIN_PAYLOAD_IDS.contains(id)) rabbitAuth$loginPayloads.put(id, custom);
                }
                callback.cancel();
            }
        }
    }

    @Override
    public void rabbitAuth$replayLoginPayloads(ServerGamePacketListenerImpl listener) {
        List<ServerboundCustomPayloadPacket> pending;
        synchronized (rabbitAuth$loginPayloads) {
            if (getPacketListener() != listener || Protection.locked(listener.player)) return;
            pending = List.copyOf(rabbitAuth$loginPayloads.values());
            rabbitAuth$loginPayloads.clear();
        }
        for (var packet : pending) {
            if (!listener.isAcceptingMessages() || getPacketListener() != listener) break;
            packet.handle(listener);
        }
    }
    @ModifyVariable(method = "send(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;Z)V",
            at = @At("HEAD"), argsOnly = true)
    private Packet<?> rabbitAuth$outbound(Packet<?> packet) {
        return getPacketListener() instanceof ServerGamePacketListenerImpl listener ? Protection.mask(packet, listener.player) : packet;
    }
}
