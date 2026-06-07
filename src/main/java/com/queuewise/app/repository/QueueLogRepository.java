package com.queuewise.app.repository;

import com.queuewise.app.entity.QueueLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface QueueLogRepository extends JpaRepository<QueueLog, Long> {

    List<QueueLog> findByServiceCounterIdOrderByEventTimeDesc(Long counterId);
}
