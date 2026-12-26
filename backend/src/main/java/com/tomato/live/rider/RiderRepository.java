package com.tomato.live.rider;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RiderRepository extends JpaRepository<Rider, String> {

    Optional<Rider> findByUserId(String userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Rider r where r.id = :id")
    Optional<Rider> lockById(@Param("id") String id);

    @Query("select r from Rider r where r.id in :ids and r.status = 'ONLINE' and r.activeOrderCount < r.maxCapacity")
    List<Rider> findEligibleByIds(@Param("ids") Collection<String> ids);

    @Query("select r from Rider r where r.status = 'ONLINE' and r.lastSeenAt is not null and r.lastSeenAt < :cutoff")
    List<Rider> findStaleOnlineRiders(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("update Rider r set r.status = 'OFFLINE' where r.id in :ids and r.status = 'ONLINE'")
    int markOfflineByIds(@Param("ids") Collection<String> ids);
}
