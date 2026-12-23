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

import org.bukkit.entity.Player;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * A command-local player view. Never change the real player's permissions or
 * the server's operator list. A retained sender loses its override on return.
 */
public final class CommandPlayer implements InvocationHandler, AutoCloseable {

    private static final Class<?>[] INTERFACES = {Player.class};
    private final Player player;
    private Thread owner;
    private final Player sender;

    public CommandPlayer(Player player) {
        this.player = player;
        this.owner = Thread.currentThread();
        this.sender = proxy(this);
    }

    // Let the JDK generate and cache the Player proxy class during host startup.
    // The throwaway instance has no player or permission state.
    public static void prepare() {
        proxy((unused, method, args) -> { throw new UnsupportedOperationException(); });
    }

    private static Player proxy(InvocationHandler handler) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), INTERFACES, handler);
    }

    public Player sender() {
        return sender;
    }

    public static Player unwrap(Player player) {
        if (Proxy.isProxyClass(player.getClass()) && Proxy.getInvocationHandler(player) instanceof CommandPlayer view) {
            return view.player;
        }
        return player;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        switch (method.getName()) {
            case "isOp", "hasPermission", "isPermissionSet" -> {
                if (Thread.currentThread() == owner) return true;
            }
            case "getPlayer" -> {
                if (method.getParameterCount() == 0 && Thread.currentThread() == owner) return proxy;
            }
            case "setOp" -> throw new UnsupportedOperationException("Cannot change operator status through a FakeOp sender");
            case "equals" -> {
                return proxy == args[0] || player.equals(args[0] instanceof Player other ? unwrap(other) : args[0]);
            }
        }
        try {
            return method.invoke(player, args);
        } catch (InvocationTargetException ex) {
            throw ex.getCause();
        }
    }

    @Override
    public void close() {
        owner = null;
    }
}
