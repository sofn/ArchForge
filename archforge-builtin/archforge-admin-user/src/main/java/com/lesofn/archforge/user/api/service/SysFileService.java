package com.lesofn.archforge.user.api.service;

import com.lesofn.archforge.user.api.domain.SysFile;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * 文件元数据服务接口
 */
public interface SysFileService {

    SysFile create(SysFile sysFile);

    Optional<SysFile> findById(Long id);

    /** The ids among {@code ids} that exist — one query for a page of covers. */
    Set<Long> existingIds(Collection<Long> ids);

    /** The ids among {@code ids} that exist, are not soft-deleted, and are publicly visible. */
    Set<Long> existingPublicIds(Collection<Long> ids);

    Page<SysFile> findFiles(String originalName, String storageType, Pageable pageable);

    void deleteById(Long id);
}
