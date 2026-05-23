package com.platform.auth.repository;

import com.platform.auth.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByProviderAndProviderId(String provider, String providerId);

    Optional<User> findByEmailHash(String emailHash);

    Optional<User> findByMobileHash(String mobileHash);

    boolean existsByEmailHash(String emailHash);

    boolean existsByMobileHash(String mobileHash);
}
