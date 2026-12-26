package com.tomato.live.offer;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RiderOfferRepository extends JpaRepository<RiderOffer, String> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from RiderOffer o where o.id = :id")
    Optional<RiderOffer> lockById(@Param("id") String id);

    @Query("select o from RiderOffer o where o.riderId = :riderId and o.status = 'PENDING' and o.expiresAt > :now order by o.createdAt asc")
    List<RiderOffer> findActiveByRider(@Param("riderId") String riderId, @Param("now") Instant now);

    @Query("select o from RiderOffer o where o.orderId = :orderId and o.status = 'PENDING'")
    Optional<RiderOffer> findPendingByOrderId(@Param("orderId") String orderId);

    @Query("select distinct o.riderId from RiderOffer o where o.orderId = :orderId")
    List<String> findTriedRiderIdsByOrderId(@Param("orderId") String orderId);

    @Query("select o.id from RiderOffer o where o.status = 'PENDING' and o.expiresAt <= :now")
    List<String> findExpiredOfferIds(@Param("now") Instant now);

    @Query("select o.riderId from RiderOffer o where o.status = 'PENDING' and o.expiresAt > :now and o.riderId in :riderIds")
    List<String> findRiderIdsWithPendingOffer(@Param("riderIds") Collection<String> riderIds, @Param("now") Instant now);

    List<RiderOffer> findByOrderIdOrderByCreatedAtAsc(String orderId);
}
