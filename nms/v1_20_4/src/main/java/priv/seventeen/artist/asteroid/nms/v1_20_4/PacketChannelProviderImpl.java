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
package priv.seventeen.artist.asteroid.nms.v1_20_4;

import io.netty.channel.Channel;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.bukkit.craftbukkit.v1_20_R3.entity.CraftPlayer;
import org.bukkit.entity.Player;
import priv.seventeen.artist.asteroid.internal.PacketHandlerImpl;
import priv.seventeen.artist.asteroid.internal.ChunkTracker;

public class PacketChannelProviderImpl implements PacketHandlerImpl.ChannelProvider {

    // 第一次读取真实玩家通道时才解析字段；缓存不持有玩家、连接或通道对象。
    private static final class Access {
        private static final VarHandle CONNECTION = findUniqueField(ServerGamePacketListenerImpl.class, Connection.class);
        private static final VarHandle CHANNEL = findUniqueField(Connection.class, Channel.class);
    }

    private static VarHandle findUniqueField(Class<?> owner, Class<?> fieldType) {
        Field found = null;
        for (Class<?> current = owner; current != null && current != Object.class; current = current.getSuperclass()) {
            for (Field field : current.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType() != fieldType) continue;
                if (found != null) {
                    throw new IllegalStateException("原生通道字段存在多个候选：" + owner.getName() + " / " + fieldType.getName());
                }
                found = field;
            }
        }
        if (found == null) {
            throw new IllegalStateException("未找到原生通道字段：" + owner.getName() + " / " + fieldType.getName());
        }
        try {
            return MethodHandles.privateLookupIn(found.getDeclaringClass(), MethodHandles.lookup()).unreflectVarHandle(found);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException("无法访问原生通道字段：" + owner.getName() + " / " + fieldType.getName(), failure);
        }
    }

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
            Connection connection = (Connection) Access.CONNECTION.get(cp.getHandle().connection);
            return (Channel) Access.CHANNEL.get(connection);
        }
        return null;
    }
}
