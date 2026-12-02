package edu.ncu.systemdesign.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;

import java.time.Instant;

@MappedSuperclass
public abstract class UpdatedEntity extends CreatedEntity {
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Override
    @PrePersist
    protected void onCreate() {
        super.onCreate();
        if (updatedAt == null) updatedAt = Instant.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }

    public Instant getUpdatedAt() { return updatedAt; }
}
