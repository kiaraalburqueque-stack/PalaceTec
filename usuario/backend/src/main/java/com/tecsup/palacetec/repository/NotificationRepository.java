package com.tecsup.palacetec.repository;

import com.tecsup.palacetec.entity.Notification;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /** Las vigentes: sin vencimiento o que todavía no vencen. */
    @Query("""
            select n from Notification n
            where n.userId = :userId and (n.expiresAt is null or n.expiresAt > :now)
            order by n.createdAt desc, n.id desc""")
    List<Notification> findVisible(Long userId, Instant now, Pageable page);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Query("""
            select count(n) from Notification n
            where n.userId = :userId and n.readAt is null and (n.expiresAt is null or n.expiresAt > :now)""")
    long countUnread(Long userId, Instant now);

    @Modifying
    @Query("update Notification n set n.readAt = :now where n.userId = :userId and n.readAt is null")
    int markAllRead(Long userId, Instant now);
}
