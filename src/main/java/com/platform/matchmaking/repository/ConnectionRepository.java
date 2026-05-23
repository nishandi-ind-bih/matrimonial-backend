package com.platform.matchmaking.repository;

import com.platform.matchmaking.entity.Connection;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ConnectionRepository extends JpaRepository<Connection, UUID> {

    @Query("SELECT c FROM Connection c WHERE (c.userA.id = :userId OR c.userB.id = :userId) AND c.status = 'active'")
    Page<Connection> findActiveConnectionsForUser(UUID userId, Pageable pageable);

    @Query("SELECT c FROM Connection c WHERE (c.userA.id = :a AND c.userB.id = :b) OR (c.userA.id = :b AND c.userB.id = :a)")
    Optional<Connection> findBetweenUsers(UUID a, UUID b);

    @Query("SELECT c FROM Connection c WHERE c.id = :id AND (c.userA.id = :userId OR c.userB.id = :userId)")
    Optional<Connection> findByIdAndMember(UUID id, UUID userId);
}
