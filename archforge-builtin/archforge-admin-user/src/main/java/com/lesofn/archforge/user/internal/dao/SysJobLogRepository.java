package com.lesofn.archforge.user.internal.dao;

import com.lesofn.archforge.user.api.domain.SysJobLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface SysJobLogRepository extends JpaRepository<SysJobLog, Long> {

    Page<SysJobLog> findByJobIdOrderByStartedAtDesc(Long jobId, Pageable pageable);

    @Modifying
    @Query("delete from SysJobLog log where log.startedAt < :cutoff")
    int deleteBefore(@Param("cutoff") LocalDateTime cutoff);
}
