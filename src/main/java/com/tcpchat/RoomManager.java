package com.tcpchat;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;

public final class RoomManager {
    static final int DEFAULT_MAX_ROOMS = 256;

    record RoomStats(int publicRooms, int privateRooms, int e2eeRooms, int attachmentCount, long attachmentBytes) {}

    private final ConcurrentHashMap<String, Room> rooms = new ConcurrentHashMap<>();
    private final Object capacityLock = new Object();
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
        synchronized (capacityLock) {
            existing = rooms.get(name);
            if (existing != null) {
                return existing;
            }
            if (rooms.size() >= maxRooms) {
                return null;
            }
            Room created = new Room(name, departures, this::onRoomClosed, idleEmptyMs);
            rooms.put(name, created);
            return created;
        }
    }

    void removeIfUnopened(Room room) {
        if (room == null) {
            return;
        }
        synchronized (room.lock()) {
            if (!room.isOpen() && !room.isClosed() && room.registry().usernames().isEmpty()) {
                synchronized (capacityLock) {
                    rooms.remove(room.name(), room);
                }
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
        boolean removed;
        synchronized (capacityLock) {
            removed = rooms.remove(room.name(), room);
        }
        if (removed && onRoomsChanged != null) {
            onRoomsChanged.run();
        }
    }

    public List<Protocol.RoomSummary> listActiveRooms() {
        return rooms.values().stream()
                .filter(room -> room.isOpen() && !room.isPrivate())
                .map(Room::summary)
                .sorted(Comparator.comparing(Protocol.RoomSummary::room))
                .toList();
    }

    RoomStats snapshotStats() {
        int pub = 0;
        int priv = 0;
        int e2ee = 0;
        int attCount = 0;
        long attBytes = 0L;
        for (Room room : rooms.values()) {
            synchronized (room.lock()) {
                if (!room.isOpen() || room.isClosed()) {
                    continue;
                }
                if (room.isPrivate()) {
                    priv++;
                    if (room.isE2ee()) {
                        e2ee++;
                    }
                } else {
                    pub++;
                }
                attCount += room.attachments().count();
                attBytes += room.attachments().totalBytes();
            }
        }
        return new RoomStats(pub, priv, e2ee, attCount, attBytes);
    }
}
