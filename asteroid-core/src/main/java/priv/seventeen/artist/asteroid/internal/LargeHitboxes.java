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

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ProjectileLaunchEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import priv.seventeen.artist.asteroid.entity.IEntityNMS;
import priv.seventeen.artist.asteroid.util.PaperCompat;

import java.lang.ref.WeakReference;
import java.lang.reflect.ParameterizedType;
import java.util.*;

/** Consumer-scoped index. Never inserts an entity into a second vanilla section. */
public final class LargeHitboxes implements IEntityNMS.SizeController, Listener {
    // Spawning into a chunk that is not ticking yet can briefly leave a live entity invalid.
    private static final int MAX_PENDING_TICKS = 100;

    public interface Adapter {
        void target(Entity entity, double width, double height);
        void sweep(Projectile projectile, double minX, double minY, double minZ,
                   double maxX, double maxY, double maxZ, Contact[] contacts);
        void reset(Entity entity);
        List<Runnable> spigotTickables();
    }

    private final Plugin owner;
    private final IEntityNMS nms;
    private final Adapter adapter;
    private final Map<World, Scene> scenes = new IdentityHashMap<>();
    private final Location pos = new Location(null, 0, 0, 0);
    private BukkitTask task;
    private final Runnable afterMovement = this::refreshReach;
    private List<Runnable> spigotTicks;

    public static IEntityNMS.SizeController create(Plugin owner, IEntityNMS nms, Adapter adapter) {
        // A world-wide scheduler is not an entity thread on Folia.
        if (PaperCompat.isFolia()) return nms::setSize;
        return new LargeHitboxes(owner, nms, adapter);
    }

    private LargeHitboxes(Plugin owner, IEntityNMS nms, Adapter adapter) {
        this.owner = owner;
        this.nms = nms;
        this.adapter = adapter;
    }

    @Override
    public void setSize(Entity entity, float width, float height) {
        if (!Float.isFinite(width) || !Float.isFinite(height)) throw new IllegalArgumentException("Non-finite entity dimensions");
        nms.setSize(entity, width, height);
        World world = entity.getWorld();
        Scene scene = scenes.get(world);
        if (scene != null) scene.forget(entity);
        // Paper searches two blocks beyond the swept box. Bound the largest query
        // independently of untrusted sizes; leave the physical size policy to the server.
        if (width <= 0 || height <= 0 || (width <= 4 && height <= 2)
                || width > 128 || height > 128 || entity instanceof Projectile) return;
        if (task == null) {
            Bukkit.getPluginManager().registerEvents(this, owner);
            if (PaperCompat.isPaper()) PaperEndTick.listen(this);
            task = Bukkit.getScheduler().runTaskTimer(owner, this::tick, 1, 1);
        }
        if (scene == null) scenes.put(world, scene = new Scene());
        Target target = new Target(entity, width, height, adapter);
        scene.targets.put(entity.getUniqueId(), target);
        if (entity.isValid()) scene.update(target);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void shot(ProjectileLaunchEvent event) {
        Projectile projectile = event.getEntity();
        Scene scene = scenes.get(projectile.getWorld());
        if (scene != null) {
            scene.shots.add(projectile);
            scene.prepare(projectile);
        }
    }

    @EventHandler
    public void loaded(EntitiesLoadEvent event) {
        Scene scene = scenes.get(event.getWorld());
        if (scene != null) for (Entity e : event.getEntities()) {
            if (e instanceof Projectile shot) scene.shots.add(shot);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unloaded(WorldUnloadEvent event) {
        Scene scene = scenes.remove(event.getWorld());
        if (scene != null) scene.close();
    }

    @EventHandler
    public void disable(PluginDisableEvent event) {
        if (event.getPlugin() != owner) return;
        scenes.values().forEach(Scene::close);
        scenes.clear();
        stop();
    }

    private void stop() {
        if (spigotTicks != null) {
            spigotTicks.remove(afterMovement);
            spigotTicks = null;
        }
        if (task != null) task.cancel();
        task = null;
        HandlerList.unregisterAll(this);
        pos.setWorld(null);
    }

    private void tick() {
        if (PaperCompat.isSpigot() && spigotTicks == null) {
            spigotTicks = adapter.spigotTickables();
            spigotTicks.add(afterMovement);
        }
        scenes.entrySet().removeIf(entry -> {
            Scene scene = entry.getValue();
            scene.tick(entry.getKey());
            if (!scene.targets.isEmpty()) return false;
            scene.close();
            return true;
        });
        if (scenes.isEmpty()) stop();
    }

    // Movement rewrites the box after the scheduler runs. Use the current position
    // for the server's normal closest-point reach check between world ticks.
    private void refreshReach() {
        for (Scene scene : scenes.values()) {
            for (Target t : scene.targets.values()) {
                if (t.height > 64 || t.half > 32) t.contact.refresh();
            }
        }
    }

    private static final class PaperEndTick {
        static void listen(LargeHitboxes listener) {
            Bukkit.getPluginManager().registerEvent(com.destroystokyo.paper.event.server.ServerTickEndEvent.class,
                    listener, EventPriority.MONITOR, (ignored, event) -> listener.refreshReach(), listener.owner);
        }
    }

    // Spigot has addTickable but no corresponding remove method. Keep the exact
    // list so we can detach our callback on the last removal or plugin disable.
    @SuppressWarnings("unchecked")
    public static List<Runnable> tickables(Class<?> type, Object server) {
        for (var f : type.getDeclaredFields()) {
            if (f.getType() != List.class || !(f.getGenericType() instanceof ParameterizedType p)
                    || p.getActualTypeArguments()[0] != Runnable.class) continue;
            try {
                f.setAccessible(true);
                return (List<Runnable>) f.get(server);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalStateException("Missing server tickables");
    }

    // Coarser than vanilla sections so a typical boss has only a few memberships.
    private static int cell(double value) { return ((int) Math.floor(value)) >> 5; }
    private static long key(int x, int y, int z) {
        return ((long) x << 42) | ((long) z & 0x1fffffL) << 21 | ((long) y & 0x1fffffL);
    }

    /** A moving target may have rebuilt its physical box since the scheduler ran. */
    public static final class Contact {
        private final WeakReference<Target> ref;

        private Contact(Target target) {
            ref = new WeakReference<>(target);
        }

        public void refresh() {
            Target t = ref.get();
            if (t != null && t.entity.isValid() && t.entity.getWidth() == t.half * 2
                    && t.entity.getHeight() == t.height) {
                t.adapter.target(t.entity, t.half * 2, t.height);
            }
        }
    }

    private static final class Target {
        final Entity entity;
        final Adapter adapter;
        final Contact contact = new Contact(this);
        final double half, height;
        double x, y, z;
        int x0 = 1, y0, z0, x1, y1, z1;
        int pendingTicks;
        int visited;
        Target(Entity entity, double width, double height, Adapter adapter) {
            this.entity = entity;
            this.adapter = adapter;
            this.half = width / 2;
            this.height = height;
        }
    }


    private final class Scene {
        final Map<UUID, Target> targets = new HashMap<>();
        final Map<Long, List<Target>> cells = new HashMap<>();
        final List<Contact> contacts = new ArrayList<>();
        final Set<Projectile> shots = Collections.newSetFromMap(new IdentityHashMap<>());
        int sequence;

        void forget(Entity entity) {
            Target old = targets.remove(entity.getUniqueId());
            if (old != null) release(old);
        }

        void release(Target target) {
            target.contact.ref.clear();
            index(target, false);
            adapter.reset(target.entity);
        }

        void close() {
            targets.values().forEach(t -> {
                t.contact.ref.clear();
                adapter.reset(t.entity);
            });
            shots.forEach(adapter::reset);
        }

        void tick(World world) {
            targets.values().removeIf(t -> {
                if (t.entity.getWorld() != world
                        || t.entity.getWidth() != t.half * 2 || t.entity.getHeight() != t.height) {
                    release(t);
                    return true;
                }
                if (!t.entity.isValid()) {
                    if (t.entity.isDead() || ++t.pendingTicks > MAX_PENDING_TICKS) {
                        release(t);
                        return true;
                    }
                    // Pending targets must not participate in sweeps at their old location.
                    if (t.x0 <= t.x1) {
                        index(t, false);
                        t.x0 = 1;
                        t.x1 = 0;
                        adapter.reset(t.entity);
                    }
                    return false;
                }
                t.pendingTicks = 0;
                update(t);
                return false;
            });
            if (targets.isEmpty()) return;
            shots.removeIf(p -> {
                if (!p.isValid() || p.getWorld() != world || (p instanceof AbstractArrow a && a.isInBlock())) {
                    adapter.reset(p);
                    return true;
                }
                prepare(p);
                return false;
            });
        }

        void index(Target t, boolean add) {
            for (int i = t.x0; i <= t.x1; i++)
                for (int j = t.y0; j <= t.y1; j++)
                    for (int k = t.z0; k <= t.z1; k++) {
                        long id = key(i, j, k);
                        if (add) cells.computeIfAbsent(id, ignored -> new ArrayList<>()).add(t);
                        else {
                            List<Target> list = cells.get(id);
                            list.remove(t);
                            if (list.isEmpty()) cells.remove(id);
                        }
                    }
        }

        void update(Target t) {
            t.entity.getLocation(pos);
            t.x = pos.getX();
            t.y = pos.getY();
            t.z = pos.getZ();
            adapter.target(t.entity, t.half * 2, t.height);
            int x0 = cell(t.x - t.half), y0 = cell(t.y), z0 = cell(t.z - t.half);
            int x1 = cell(t.x + t.half), y1 = cell(t.y + t.height), z1 = cell(t.z + t.half);
            if (x0 == t.x0 && y0 == t.y0 && z0 == t.z0 && x1 == t.x1 && y1 == t.y1 && z1 == t.z1) return;
            index(t, false);
            t.x0 = x0; t.y0 = y0; t.z0 = z0;
            t.x1 = x1; t.y1 = y1; t.z1 = z1;
            index(t, true);
        }

        // One reusable, main-thread query per world; no entity search per projectile.
        double x0, y0, z0, x1, y1, z1;
        double minX, minY, minZ, maxX, maxY, maxZ;

        void prepare(Projectile shot) {
            adapter.reset(shot);
            shot.getLocation(pos);
            Vector v = shot.getVelocity();
            if (!Double.isFinite(v.lengthSquared()) || v.lengthSquared() == 0) return;
            x0 = pos.getX() + Math.min(v.getX(), 0) - .4;
            y0 = pos.getY() + Math.min(v.getY(), 0) - .4;
            z0 = pos.getZ() + Math.min(v.getZ(), 0) - .4;
            x1 = pos.getX() + Math.max(v.getX(), 0) + .4;
            y1 = pos.getY() + Math.max(v.getY(), 0) + .4;
            z1 = pos.getZ() + Math.max(v.getZ(), 0) + .4;
            minX = minY = minZ = Double.POSITIVE_INFINITY;
            maxX = maxY = maxZ = Double.NEGATIVE_INFINITY;
            sequence++;
            int a = cell(x0), b = cell(y0), c = cell(z0);
            int d = cell(x1), e = cell(y1), f = cell(z1);
            if ((double)(d - a + 1) * (e - b + 1) * (f - c + 1) > 64) {
                targets.values().forEach(this::include);
            } else {
                for (int i = a; i <= d; i++)
                    for (int j = b; j <= e; j++)
                        for (int k = c; k <= f; k++) {
                            List<Target> list = cells.get(key(i, j, k));
                            if (list != null) for (Target t : list) include(t);
                        }
            }
            if (!contacts.isEmpty()) {
                adapter.sweep(shot, minX, minY, minZ, maxX, maxY, maxZ, contacts.toArray(Contact[]::new));
                contacts.clear();
            }
        }

        void include(Target t) {
            if (t.visited == sequence) return;
            t.visited = sequence;
            if (x0 > t.x + t.half || x1 < t.x - t.half || y0 > t.y + t.height || y1 < t.y
                    || z0 > t.z + t.half || z1 < t.z - t.half) return;
            // Normal candidate gathering already covers anchors within this padding.
            if (t.x >= x0 - 2 && t.x <= x1 + 2 && t.y >= y0 - 2 && t.y <= y1 + 2
                    && t.z >= z0 - 2 && t.z <= z1 + 2) return;
            contacts.add(t.contact);
            minX = Math.min(minX, t.x - .01); maxX = Math.max(maxX, t.x + .01);
            minY = Math.min(minY, t.y - .01); maxY = Math.max(maxY, t.y + .01);
            minZ = Math.min(minZ, t.z - .01); maxZ = Math.max(maxZ, t.z + .01);
        }
    }
}
