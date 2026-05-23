package com.platform.profile.repository;

import com.platform.profile.entity.UserCondition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface UserConditionRepository extends JpaRepository<UserCondition, UUID> {

    List<UserCondition> findByUserId(UUID userId);

    @Query("SELECT uc FROM UserCondition uc WHERE uc.user.id IN :userIds")
    List<UserCondition> findByUserIdIn(Collection<UUID> userIds);

    void deleteByUserId(UUID userId);
}
