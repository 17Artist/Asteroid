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
package priv.seventeen.artist.asteroid.nms.v1_21_11;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.bukkit.util.BoundingBox;
import priv.seventeen.artist.asteroid.entity.StaticCollider;

final class StaticColliderImpl extends CustomEntityImpl implements StaticCollider {
    private final AABB bounds;

    StaticColliderImpl(ServerLevel level, BoundingBox box) {
        super(level);
        noPhysics = false;
        bounds = new AABB(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ());
        setPos(box.getCenterX(), box.getMinY(), box.getCenterZ());
        nmsSetSize(Math.max(box.getWidthX(), box.getWidthZ()), box.getHeight());
        setBoundingBox(bounds);
        if (!bounds.equals(getBoundingBox())) {
            throw new IllegalArgumentException("Static collider bounds exceed the server's supported dimensions");
        }
    }

    // Paper caches this during construction, before bounds is assigned.
    @Override
    public boolean moonrise$isHardCollidingUncached() {
        return true;
    }

    @Override
    public boolean canBeCollidedWith(Entity other) {
        return true;
    }

    @Override
    protected AABB makeBoundingBox(Vec3 pos) {
        return bounds == null ? super.makeBoundingBox(pos) : bounds;
    }

    @Override
    public void tick() {
        // A static proxy must not run living-entity physics, AI or mount logic.
    }

    @Override
    public void remove() {
        if (!isRemoved()) super.remove();
    }
}
