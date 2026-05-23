package com.platform.profile.entity;

import com.platform.auth.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "user_conditions")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserCondition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "condition_type", nullable = false, length = 50)
    @Enumerated(EnumType.STRING)
    private ConditionType conditionType;

    @Column(name = "encrypted_detail")
    private byte[] encryptedDetail;

    @CreationTimestamp
    @Column(name = "self_declared_at", updatable = false)
    private OffsetDateTime selfDeclaredAt;

    @Column(nullable = false)
    private boolean verified = false;

    public enum ConditionType {
        hiv_positive, disability, other
    }
}
