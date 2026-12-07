package com.freshloop.settings.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Column;
import jakarta.persistence.Version;
import java.sql.Types;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Store {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    private String name;
    @JdbcTypeCode(Types.CHAR)
    @Column(length = 3, nullable = false)
    private String currency;
    private Instant createdAt;
    @Column(length = 60)
    private String timezone;
    private int nearExpiryDays;
    private long inventoryRevision;
    @Version
    private long version;
    @UpdateTimestamp
    private Instant updatedAt;
}
