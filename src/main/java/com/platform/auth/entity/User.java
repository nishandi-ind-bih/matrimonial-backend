package com.platform.auth.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, length = 20)
    private String provider;

    @Column(name = "provider_id", nullable = false)
    private String providerId;

    @Column(name = "encrypted_email")
    private byte[] encryptedEmail;

    @Column(name = "email_hash", unique = true, length = 64)
    private String emailHash;

    @Column(name = "encrypted_mobile")
    private byte[] encryptedMobile;

    @Column(name = "mobile_hash", unique = true, length = 64)
    private String mobileHash;

    @Column(name = "mobile_verified", nullable = false)
    private boolean mobileVerified = false;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified = false;

    @Column(name = "account_status", nullable = false, length = 30)
    @Enumerated(EnumType.STRING)
    private AccountStatus accountStatus = AccountStatus.pending_verification;

    @Column(name = "consent_given_at")
    private OffsetDateTime consentGivenAt;

    @Column(name = "data_deletion_requested_at")
    private OffsetDateTime dataDeletionRequestedAt;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public enum AccountStatus {
        pending_verification, active, suspended, deleted
    }
}
