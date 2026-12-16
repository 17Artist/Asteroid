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
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/**
 * One stationary, non-persistent server collider. The caller owns its lifetime.
 * Use the Bukkit entity for identification and tracking, not for relocation.
 */
public interface StaticCollider {

    int getEntityId();

    @NotNull UUID getUniqueId();

    @NotNull Entity getBukkitEntity();

    /** A snapshot of the actual world-space bounds, not the nominal entity dimensions. */
    default @NotNull BoundingBox getBounds() {
        return getBukkitEntity().getBoundingBox();
    }

    // On Spigot-mapped servers Entity.isRemoved() has an obfuscated name and
    // therefore cannot implement this API method for us.
    default boolean isRemoved() {
        return !getBukkitEntity().isValid();
    }

    /** Safe to call again after removal. */
    void remove();
}
