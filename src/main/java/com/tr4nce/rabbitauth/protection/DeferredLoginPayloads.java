package com.tr4nce.rabbitauth.protection;

import net.minecraft.server.network.ServerGamePacketListenerImpl;

public interface DeferredLoginPayloads {
    void rabbitAuth$replayLoginPayloads(ServerGamePacketListenerImpl listener);
}
