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
package priv.seventeen.artist.asteroid.internal;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import priv.seventeen.artist.asteroid.packet.SentChunks;

import java.util.function.LongConsumer;

/** One writer (the channel), read from the player thread. Never call Bukkit from a write. */
public final class ChunkTracker {
    private final LongOpenHashSet keys = new LongOpenHashSet();
    private Object dimension;
    private Snapshot published;

    ChunkTracker(Object dimension) {
        this.dimension = dimension;
    }

    private static long pack(int x, int z) {
        return (x & 0xffffffffL) | ((long) z << 32);
    }

    public synchronized void load(int x, int z) {
        if (keys.add(pack(x, z))) published = null;
    }

    public synchronized void forget(int x, int z) {
        if (keys.remove(pack(x, z))) published = null;
    }

    public synchronized void respawn(Object nextDimension) {
        // A death in the same dimension keeps the client's chunk source.
        if (!nextDimension.equals(dimension)) {
            dimension = nextDimension;
            keys.clear();
            published = null;
        }
    }

    synchronized SentChunks snapshot(Object currentDimension) {
        if (!dimension.equals(currentDimension)) return null;
        if (published == null) published = new Snapshot(keys.clone());
        return published;
    }

    private static final class Snapshot implements SentChunks {
        private final LongOpenHashSet chunks;
        Snapshot(LongOpenHashSet chunks) { this.chunks = chunks; }

        @Override public int size() { return chunks.size(); }
        @Override public boolean contains(int x, int z) { return chunks.contains(pack(x, z)); }
        @Override public void forEachKey(LongConsumer consumer) { chunks.forEach(consumer); }
    }
}
