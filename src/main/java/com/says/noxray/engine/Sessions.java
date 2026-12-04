package com.says.noxray.engine;

import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 在线玩家位置索引。只保存简单字段，可在任意线程筛选。 */
public final class Sessions {

    private final ConcurrentHashMap<UUID, PlayerSession> sessions = new ConcurrentHashMap<>();

    public void track(Player player) {
        PlayerSession session = new PlayerSession(player);
        sessions.put(player.getUniqueId(), session);
    }

    public void update(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        PlayerSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            track(player);
        } else {
            session.update(player);
        }
    }

    public void update(Player player, int chunkX, int chunkZ) {
        PlayerSession session = sessions.get(player.getUniqueId());
        if (session == null) {
            track(player);
            session = sessions.get(player.getUniqueId());
        }
        if (session != null) {
            session.update(player.getWorld(), chunkX, chunkZ);
        }
    }

    public void remove(Player player) {
        sessions.remove(player.getUniqueId());
    }

    public PlayerSession get(Player player) {
        return sessions.get(player.getUniqueId());
    }

    public PlayerSession get(UUID uuid) {
        return sessions.get(uuid);
    }

    public PlayerSession getByName(String name) {
        if (name == null) {
            return null;
        }
        for (PlayerSession session : sessions.values()) {
            if (session.getName().equalsIgnoreCase(name)) {
                return session;
            }
        }
        return null;
    }

    public Collection<PlayerSession> all() {
        return new ArrayList<>(sessions.values());
    }

    public List<PlayerSession> near(String worldName, int chunkX, int chunkZ, int radiusChunks) {
        List<PlayerSession> result = new ArrayList<>();
        for (PlayerSession session : sessions.values()) {
            if (session.isNear(worldName, chunkX, chunkZ, radiusChunks)) {
                result.add(session);
            }
        }
        return result;
    }

    public int size() {
        return sessions.size();
    }

    public void clear() {
        sessions.clear();
    }
}
