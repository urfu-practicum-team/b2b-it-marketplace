package ru.urfu.marketplace.market.deals.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "platform_settings")
public class PlatformSetting {
    @Id
    private String key;
    private String value;
    private UUID updatedBy;
    private Instant updatedAt;

    protected PlatformSetting() {}

    public PlatformSetting(String key, String value, UUID updatedBy) {
        this.key = key;
        this.value = value;
        this.updatedBy = updatedBy;
        updatedAt = Instant.now();
    }

    public String getValue() { return value; }
    public Instant getUpdatedAt() { return updatedAt; }

    public void change(String value, UUID updatedBy) {
        this.value = value;
        this.updatedBy = updatedBy;
        updatedAt = Instant.now();
    }
}
