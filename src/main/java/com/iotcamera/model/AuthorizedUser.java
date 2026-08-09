package com.iotcamera.model;

import java.time.Instant;

/**
 * Entity model representing an authorized face profile record stored in the H2 Database.
 */
public class AuthorizedUser {

    private final long id;
    private final String name;
    private final String imagePath;
    private final Instant registeredAt;

    public AuthorizedUser(long id, String name, String imagePath, Instant registeredAt) {
        this.id = id;
        this.name = name;
        this.imagePath = imagePath;
        this.registeredAt = registeredAt;
    }

    public long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getImagePath() {
        return imagePath;
    }

    public Instant getRegisteredAt() {
        return registeredAt;
    }

    @Override
    public String toString() {
        return String.format("User #%d: %s | Registered: %s | File: %s", id, name, registeredAt, imagePath);
    }
}
