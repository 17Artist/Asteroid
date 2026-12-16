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

import org.bukkit.World;
import org.bukkit.util.BoundingBox;
import org.jetbrains.annotations.NotNull;

/** Optional extension of the version-specific entity factory. */
public interface StaticColliderFactory {

    @NotNull StaticCollider createStaticCollider(@NotNull World world, @NotNull BoundingBox bounds);

    static void checkBounds(@NotNull World world, @NotNull BoundingBox box) {
        double x = box.getCenterX(), z = box.getCenterZ();
        if (!(box.getWidthX() > 0 && box.getWidthZ() > 0 && box.getHeight() > 0)
                || !Double.isFinite(box.getWidthX()) || !Double.isFinite(box.getWidthZ())
                || !Double.isFinite(box.getHeight()) || !Double.isFinite(x) || !Double.isFinite(z)
                || Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000) {
            throw new IllegalArgumentException("Invalid static collider bounds: " + box);
        }
        if (!world.isChunkLoaded((int)Math.floor(x) >> 4, (int)Math.floor(z) >> 4)) {
            throw new IllegalStateException("Collider origin chunk is not loaded");
        }
    }
}
