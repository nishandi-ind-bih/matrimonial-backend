package com.platform.matchmaking.repository;

import com.platform.matchmaking.entity.MatchmakingRequest;
import com.platform.matchmaking.entity.MatchmakingRequest.RequestStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MatchmakingRequestRepository extends JpaRepository<MatchmakingRequest, UUID> {

    Page<MatchmakingRequest> findByReceiverIdAndStatus(UUID receiverId, RequestStatus status, Pageable pageable);

    Page<MatchmakingRequest> findBySenderIdAndStatusNot(UUID senderId, RequestStatus status, Pageable pageable);

    Optional<MatchmakingRequest> findBySenderIdAndReceiverId(UUID senderId, UUID receiverId);

    boolean existsBySenderIdAndReceiverIdAndStatusIn(UUID senderId, UUID receiverId, List<RequestStatus> statuses);

    @Modifying
    @Query("UPDATE MatchmakingRequest r SET r.status = 'expired' WHERE r.status = 'pending' AND r.expiresAt < :now")
    int expirePendingRequests(OffsetDateTime now);
}
