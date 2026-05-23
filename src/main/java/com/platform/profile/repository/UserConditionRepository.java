package com.platform.profile.repository;

import com.platform.profile.entity.UserCondition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface UserConditionRepository extends JpaRepository<UserCondition, UUID> {

    List<UserCondition> findByUserId(UUID userId);

    void deleteByUserId(UUID userId);
}
