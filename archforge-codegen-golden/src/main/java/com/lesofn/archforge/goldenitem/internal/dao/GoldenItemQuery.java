package com.lesofn.archforge.goldenitem.internal.dao;

import com.lesofn.archforge.goldenitem.api.dto.GoldenItemListRequest;
import com.lesofn.archforge.common.annotation.Query;
import java.time.LocalDate;
import java.util.UUID;
import lombok.Data;
import org.jspecify.annotations.Nullable;

/** Internal typed criteria; clients cannot override logical deletion. */
@Data
public class GoldenItemQuery {

    @Query
    private Boolean deleted = false;

    @Query(blurry = "name,summary,state")
    private @Nullable String keyword;

    @Query(type = Query.Type.INNER_LIKE)
    private @Nullable String name;

    @Query(type = Query.Type.INNER_LIKE)
    private @Nullable String summary;

    @Query
    private @Nullable Long quantity;

    @Query
    private @Nullable Boolean active;

    @Query
    private @Nullable LocalDate dueDate;

    @Query(type = Query.Type.INNER_LIKE)
    private @Nullable String state;

    @Query
    private @Nullable UUID externalId;

    public static GoldenItemQuery from(GoldenItemListRequest request) {
        GoldenItemQuery criteria = new GoldenItemQuery();
        criteria.setKeyword(request.getKeyword());
        criteria.setName(request.getName());
        criteria.setSummary(request.getSummary());
        criteria.setQuantity(request.getQuantity());
        criteria.setActive(request.getActive());
        criteria.setDueDate(request.getDueDate());
        criteria.setState(request.getState());
        criteria.setExternalId(request.getExternalId());
        return criteria;
    }
}
