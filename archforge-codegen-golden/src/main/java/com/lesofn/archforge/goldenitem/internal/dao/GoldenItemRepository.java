package com.lesofn.archforge.goldenitem.internal.dao;

import com.lesofn.archforge.goldenitem.api.domain.GoldenItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface GoldenItemRepository extends JpaRepository<GoldenItem, Long>, JpaSpecificationExecutor<GoldenItem> {
}
