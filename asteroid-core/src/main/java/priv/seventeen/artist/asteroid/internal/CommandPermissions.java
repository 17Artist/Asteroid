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

import com.google.common.collect.ForwardingMap;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissibleBase;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/** Scope permission queries, not the identity of the player passed to plugins. */
public final class CommandPermissions extends PermissibleBase {

    private static final ThreadLocal<CommandPermissions> CURRENT = new ThreadLocal<>();
    private static final StackWalker CALLERS = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
    private final PermissibleBase original;

    private CommandPermissions(PermissibleBase original) {
        super(null);
        this.original = original;
    }

    private boolean active() {
        return CURRENT.get() == this;
    }


    public static boolean isRealOperator(Player player) {
        CommandPermissions previous = CURRENT.get();
        if (previous == null) return player.isOp();
        CURRENT.remove();
        try {
            return player.isOp();
        } finally {
            CURRENT.set(previous);
        }
    }

    @Override public boolean isOp() { return active() || original.isOp(); }
    @Override public boolean hasPermission(String name) { return active() || original.hasPermission(name); }
    @Override public boolean hasPermission(Permission permission) { return active() || original.hasPermission(permission); }
    @Override public boolean isPermissionSet(String name) { return active() || original.isPermissionSet(name); }
    @Override public boolean isPermissionSet(Permission permission) { return active() || original.isPermissionSet(permission); }

    @Override public void setOp(boolean value) { original.setOp(value); }
    @Override public PermissionAttachment addAttachment(Plugin plugin) { return original.addAttachment(plugin); }
    @Override public PermissionAttachment addAttachment(Plugin plugin, int ticks) { return original.addAttachment(plugin, ticks); }
    @Override public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value) {
        return original.addAttachment(plugin, name, value);
    }
    @Override public PermissionAttachment addAttachment(Plugin plugin, String name, boolean value, int ticks) {
        return original.addAttachment(plugin, name, value, ticks);
    }
    @Override public void removeAttachment(PermissionAttachment attachment) { original.removeAttachment(attachment); }
    @Override public Set<PermissionAttachmentInfo> getEffectivePermissions() { return original.getEffectivePermissions(); }
    @Override public void clearPermissions() { original.clearPermissions(); }
    @Override public void recalculatePermissions() {
        if (original != null) original.recalculatePermissions();
    }

    /**
     * CraftPlayer.isOp checks membership directly, independently of PermissibleBase.
     * Only that lookup sees the temporary answer. No entry exists to enumerate or save.
     */
    private final class Membership extends ForwardingMap<String, Object> {
        private final Map<String, Object> entries;
        private final String key;

        Membership(Map<String, Object> entries, Player player) {
            this.entries = entries;
            this.key = player.getUniqueId().toString();
        }

        @Override protected Map<String, Object> delegate() { return entries; }

        @Override public boolean containsKey(Object id) {
            return entries.containsKey(id) || (key.equals(id) && active() && playerQuery());
        }

        @Override public Object computeIfPresent(String id, BiFunction<? super String, ? super Object, ?> fn) {
            return entries.computeIfPresent(id, fn);
        }
    }


    private static boolean playerQuery() {
        return CALLERS.walk(frames -> {
            var it = frames.limit(12).iterator();
            while (it.hasNext()) {
                var frame = it.next();
                if (!Player.class.isAssignableFrom(frame.getDeclaringClass())) continue;
                return "isOp".equals(frame.getMethodName()) && it.hasNext()
                        && !PermissibleBase.class.isAssignableFrom(it.next().getDeclaringClass());
            }
            return false;
        });
    }

    public static final class Access {
        private final Field permissions;
        private final Field members;

        public Access(Class<?> human, Class<?> storedList) {
            permissions = field(human, PermissibleBase.class);
            members = field(storedList, Map.class);
        }

        private static Field field(Class<?> owner, Class<?> type) {
            Field result = null;
            for (Field field : owner.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType() != type) continue;
                if (result != null) throw new IllegalStateException("Ambiguous FakeOp field in " + owner);
                result = field;
            }
            if (result == null || !result.trySetAccessible()) {
                throw new IllegalStateException("Cannot bind FakeOp field in " + owner);
            }
            return result;
        }

        @SuppressWarnings("unchecked")
        public void run(Player player, Object operators, Runnable command) {
            CommandPermissions previous = CURRENT.get();
            try {
                PermissibleBase base = (PermissibleBase) permissions.get(player);
                Map<String, Object> entries = (Map<String, Object>) members.get(operators);
                CommandPermissions scope = new CommandPermissions(base);
                Membership view = scope.new Membership(entries, player);
                members.set(operators, view);
                try {
                    permissions.set(player, scope);
                    try {
                        CURRENT.set(scope);
                        if (!player.isOp()) throw new IllegalStateException("Unsupported FakeOp membership lookup");
                        command.run();
                    } finally {
                        if (previous == null) CURRENT.remove();
                        else CURRENT.set(previous);
                        if (permissions.get(player) == scope) permissions.set(player, base);
                    }
                } finally {
                    if (members.get(operators) == view) members.set(operators, entries);
                }
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException("Cannot scope FakeOp permissions", ex);
            }
        }
    }
}
