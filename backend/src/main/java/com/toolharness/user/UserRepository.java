package com.toolharness.user;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserRepository extends JpaRepository<User, UUID> {

    @Query("SELECT u FROM User u JOIN FETCH u.tenant WHERE LOWER(u.email) = LOWER(:email)")
    Optional<User> findByEmailWithTenant(String email);

    @Query("SELECT u FROM User u JOIN FETCH u.tenant WHERE u.id = :id AND u.tenant.id = :tenantId")
    Optional<User> findByIdAndTenantIdWithTenant(UUID id, UUID tenantId);

    @Query("SELECT u FROM User u JOIN FETCH u.tenant WHERE u.tenant.slug = :tenantSlug AND LOWER(u.username) = LOWER(:username)")
    Optional<User> findByTenantSlugAndUsernameWithTenant(String tenantSlug, String username);

    @Query("SELECT u FROM User u WHERE u.tenant.id = :tenantId")
    List<User> findAllByTenantId(UUID tenantId);
}
