/*
 * Copyright 2026 17Artist
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package priv.seventeen.artist.asteroid.nms.v1_20_2;

import io.netty.channel.Channel;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import org.bukkit.craftbukkit.v1_20_R2.entity.CraftPlayer;
import org.bukkit.entity.Player;
import priv.seventeen.artist.asteroid.internal.PacketHandlerImpl;
import priv.seventeen.artist.asteroid.internal.ChunkTracker;

public class PacketChannelProviderImpl implements PacketHandlerImpl.ChannelProvider {

    @Override
    public Object dimension(Player player) {
        return ((CraftPlayer) player).getHandle().level().dimension();
    }

    @Override
    public Runnable chunkChange(Object packet, ChunkTracker tracker) {
        if (packet instanceof ClientboundLevelChunkWithLightPacket load) {
            int x = load.getX(), z = load.getZ();
            return () -> tracker.load(x, z);
        }
        if (packet instanceof ClientboundForgetLevelChunkPacket forget) {
            int x = forget.pos().x, z = forget.pos().z;
            return () -> tracker.forget(x, z);
        }
        if (packet instanceof ClientboundRespawnPacket respawn) {
            var dimension = respawn.commonPlayerSpawnInfo().dimension();
            return () -> tracker.respawn(dimension);
        }
        return null;
    }

    @Override
    public Channel getChannel(Player player) {
        if (player instanceof CraftPlayer cp) {
            return cp.getHandle().connection.connection.channel;
        }
        return null;
    }
}
