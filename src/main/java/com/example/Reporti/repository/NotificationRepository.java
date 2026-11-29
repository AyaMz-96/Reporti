package com.example.Reporti.repository;

import com.example.Reporti.model.Notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID; // NEW

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findByUserIdOrderByCreatedAtDesc(Long userId);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    @Modifying
    @Query("update Notification n set n.read = true where n.userId = :userId and (n.read = false or n.read is null)")
    int markAllAsRead(@Param("userId") Long userId);

    // ---------- NEW : notifications par UUID Supabase ----------

    List<Notification> findByUserUuidOrderByCreatedAtDesc(UUID userUuid);

    Optional<Notification> findByIdAndUserUuid(Long id, UUID userUuid);

    @Modifying
    @Query("update Notification n set n.read = true where n.userUuid = :userUuid and (n.read = false or n.read is null)")
    int markAllAsRead(@Param("userUuid") UUID userUuid);
}