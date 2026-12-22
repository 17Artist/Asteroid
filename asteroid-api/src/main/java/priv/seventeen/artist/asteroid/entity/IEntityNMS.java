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
package priv.seventeen.artist.asteroid.entity;

import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.function.Consumer;

public interface IEntityNMS {

    void setSize(Entity target, float width, float height);

    /**
     * Create once per consumer, on the server thread. The returned setter also tracks
     * oversized combat targets until reset, removal or plugin disable on supported servers.
     * Other adapters keep the ordinary setSize behaviour.
     */
    default SizeController combatSizes(Plugin owner) {
        return this::setSize;
    }

    @FunctionalInterface
    interface SizeController {
        void setSize(Entity entity, float width, float height);
    }

    void doWithSeenBy(Entity target, Consumer<Player> action);

    void setPosition(Entity target, double x, double y, double z);

    void setRotation(Entity target, float yaw, float pitch);

    boolean isMoveKeyDown(Player target);
}
