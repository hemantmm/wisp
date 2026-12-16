package com.tcpchat;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;

public final class RoomManager {
    static final int DEFAULT_MAX_ROOMS = 256;

    private final ConcurrentHashMap<String, Room> rooms = new ConcurrentHashMap<>();
    private final ScheduledExecutorService departures;
    private final Runnable onRoomsChanged;
    private final int maxRooms;
    private final long idleEmptyMs;

    public RoomManager(ScheduledExecutorService departures) {
        this(departures, null);
    }

    RoomManager(ScheduledExecutorService departures, Runnable onRoomsChanged) {
        this(departures, onRoomsChanged, DEFAULT_MAX_ROOMS, Room.DEFAULT_IDLE_EMPTY_MS);
    }

    RoomManager(ScheduledExecutorService departures, Runnable onRoomsChanged, int maxRooms, long idleEmptyMs) {
        this.departures = departures;
        this.onRoomsChanged = onRoomsChanged;
        this.maxRooms = Math.max(1, maxRooms);
        this.idleEmptyMs = Math.max(0L, idleEmptyMs);
    }

    public Room getOrCreate(String rawName) {
        String name = Room.normalize(rawName);
        if (name == null) {
            return null;
        }
        Room existing = rooms.get(name);
        if (existing != null) {
            return existing;
        }
        if (rooms.size() >= maxRooms) {
            return null;
        }
        return rooms.computeIfAbsent(name, key -> {
            if (rooms.size() >= maxRooms) {
                return null;
            }
            return new Room(key, departures, this::onRoomClosed, idleEmptyMs);
        });
    }

    void removeIfUnopened(Room room) {
        if (room == null) {
            return;
        }
        synchronized (room.lock()) {
            if (!room.isOpen() && !room.isClosed() && room.registry().usernames().isEmpty()) {
                rooms.remove(room.name(), room);
            }
        }
    }

    public Room get(String rawName) {
        String name = Room.normalize(rawName);
        if (name == null) {
            return null;
        }
        return rooms.get(name);
    }

    private void onRoomClosed(Room room) {
        if (rooms.remove(room.name(), room) && onRoomsChanged != null) {
            onRoomsChanged.run();
        }
    }

    public List<Map<String, Object>> listActiveRooms() {
        return rooms.values().stream()
                .filter(room -> room.isOpen() && !room.isPrivate())
                .map(Room::summary)
                .sorted(Comparator.comparing(m -> String.valueOf(m.get("room"))))
                .toList();
    }
}
