package com.lesofn.archforge.cms.api.domain;

import com.lesofn.archforge.common.repository.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;
import org.hibernate.annotations.DynamicInsert;
import org.hibernate.annotations.DynamicUpdate;

@Setter
@Getter
@Accessors(chain = true)
@Entity
@Table(name = "cms_category")
@DynamicInsert
@DynamicUpdate
public class CmsCategory extends BaseEntity<CmsCategory> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 128)
    private String name;

    @Column(nullable = false, length = 128)
    private String slug;

    @Column(name = "sort_order")
    private Integer sortOrder = 0;

    /** 1=显示 0=隐藏 */
    @Column(nullable = false)
    private Integer status = 1;

    @Version
    @Column(nullable = false)
    private Long version = 0L;

    public boolean isVisible() { return Integer.valueOf(1).equals(this.status); }
}
