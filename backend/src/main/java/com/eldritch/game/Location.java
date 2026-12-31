package com.eldritch.game;

import java.util.List;
import java.util.Locale;

public class Location {
    private String id;
    private String train;
    private String ship;
    private String uncharted;
    private String space;
    private List<String> connections;

    public Location(String id, String train, String ship, String uncharted, String space, List<String> connections) {
        this.id = id;
        this.train = train;
        this.ship = ship;
        this.uncharted = uncharted;
        this.space = space;
        this.connections = connections;
    }

    public String getId() {
        return id;
    }

    public List<String> getConnections() {
        return connections;
    }

    public String getTrain() {
        return train;
    }

    public String getShip() {
        return ship;
    }

    public String getUncharted() {
        return uncharted;
    }

    public String getSpace() {
        return space;
    }

    public boolean isCity() {
        return "city".equalsIgnoreCase(space);
    }

    public boolean hasTrainConnectionTo(String destinationId) {
        return containsConnection(train, destinationId);
    }

    public boolean hasShipConnectionTo(String destinationId) {
        return containsConnection(ship, destinationId);
    }

    public boolean hasUnchartedConnectionTo(String destinationId) {
        return containsConnection(uncharted, destinationId);
    }

    private boolean containsConnection(String list, String destinationId) {
        if (list == null || list.isBlank() || destinationId == null || destinationId.isBlank()) {
            return false;
        }
        String normalized = destinationId.trim().toLowerCase(Locale.ROOT);
        for (String token : list.split(",")) {
            if (normalized.equals(token.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return "Location{" +
                "id='" + id + '\'' +
                ", train='" + train + '\'' +
                ", ship='" + ship + '\'' +
                ", uncharted='" + uncharted + '\'' +
                ", space='" + space + '\'' +
                ", connections=" + connections +
                '}';
    }

    public boolean hasClues() {
        return false;
    }
}