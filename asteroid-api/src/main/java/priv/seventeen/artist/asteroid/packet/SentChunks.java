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
package priv.seventeen.artist.asteroid.packet;

import java.util.function.LongConsumer;

/**
 * Immutable snapshot of chunks sent on a player's current connection and dimension.
 * Keys use Minecraft packing: X in the low 32 bits, Z in the high 32 bits.
 * This tracks outgoing packets, not client acknowledgement or server chunk residency.
 * A snapshot contains no player, world or connection references.
 */
public interface SentChunks {
    int size();

    boolean contains(int x, int z);

    void forEachKey(LongConsumer consumer);
}
