package com.freshloop.supplier.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Getter
@Setter
@NoArgsConstructor
public class Supplier {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID storeId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(length = 120)
    private String contactName;

    @Column(length = 254)
    private String email;

    @Column(length = 30)
    private String phone;

    private boolean active = true;

    @Version
    private long version;

    @Generated
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;
}
