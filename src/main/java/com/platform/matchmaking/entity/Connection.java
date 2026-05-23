package com.platform.matchmaking.entity;

import com.platform.auth.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "connections")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Connection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    // canonical ordering: user_id_a < user_id_b (enforced by DB CHECK constraint)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id_a", nullable = false)
    private User userA;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id_b", nullable = false)
    private User userB;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "request_id", nullable = false)
    private MatchmakingRequest request;

    @Column(nullable = false, length = 20)
    @Enumerated(EnumType.STRING)
    private ConnectionStatus status = ConnectionStatus.active;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public enum ConnectionStatus {
        active, blocked
    }

    /** Returns the other participant in the connection. */
    public User otherUser(UUID myUserId) {
        return userA.getId().equals(myUserId) ? userB : userA;
    }
}
