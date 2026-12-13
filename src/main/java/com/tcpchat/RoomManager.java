package com.tcpchat;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;

public final class RoomManager {
    private final ConcurrentHashMap<String, Room> rooms = new ConcurrentHashMap<>();
    private final ScheduledExecutorService departures;
    private final Runnable onRoomsChanged;

    public RoomManager(ScheduledExecutorService departures) {
        this(departures, null);
    }

    RoomManager(ScheduledExecutorService departures, Runnable onRoomsChanged) {
        this.departures = departures;
        this.onRoomsChanged = onRoomsChanged;
    }

    public Room getOrCreate(String rawName) {
        String name = Room.normalize(rawName);
        if (name == null) {
            return null;
        }
        return rooms.computeIfAbsent(name, key -> new Room(key, departures, this::onRoomClosed));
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
