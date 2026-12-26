package com.tomato.live.offer;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RiderAssignmentRepository extends JpaRepository<RiderAssignment, String> {
    Optional<RiderAssignment> findByOrderIdAndStatus(String orderId, AssignmentStatus status);
    List<RiderAssignment> findByRiderIdAndStatusOrderByAssignedAtDesc(String riderId, AssignmentStatus status);
    List<RiderAssignment> findByOrderIdOrderByAssignedAtAsc(String orderId);
}
