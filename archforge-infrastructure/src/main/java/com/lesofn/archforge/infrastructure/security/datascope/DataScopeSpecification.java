package com.lesofn.archforge.infrastructure.security.datascope;

import com.lesofn.archforge.common.auth.DataScopeEnum;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

/**
 * 数据权限 JPA Specification 构造器。
 *
 * <p>
 * 根据 {@link DataScopeContext} 将部门 / 本人过滤条件追加到已有的 {@link Specification} 上。
 *
 * @author sofn
 */
@Component
@RequiredArgsConstructor
public class DataScopeSpecification {

    private final Optional<DeptTreeProvider> deptTreeProvider;

    /**
     * 将数据权限条件追加到基础查询条件中。
     *
     * @param base 基础 Specification，可为 null
     * @param context 数据权限上下文
     * @return 组合后的 Specification
     */
    public <T> Specification<T> apply(Specification<T> base, @Nullable DataScopeContext context) {
        if (context == null || context.getDataScope() == null || context.getDataScope() == DataScopeEnum.ALL) {
            return base;
        }
        return (root, query, cb) -> {
            Predicate basePredicate = base == null ? cb.conjunction() : base.toPredicate(root, query, cb);
            Predicate scopePredicate = buildScopePredicate(root, cb, context);
            return cb.and(basePredicate, scopePredicate);
        };
    }

    private Predicate buildScopePredicate(Root<?> root, CriteriaBuilder cb, DataScopeContext context) {
        String deptAlias = context.getDeptAlias() == null ? "deptId" : context.getDeptAlias();
        String userAlias = context.getUserAlias() == null ? "id" : context.getUserAlias();
        Path<Long> deptPath = root.get(deptAlias);
        Path<Long> userPath = root.get(userAlias);

        DataScopeEnum scope = context.getDataScope();
        return switch (scope) {
            case SINGLE_DEPT -> {
                if (context.getDeptId() == null) {
                    yield denyAll(cb);
                }
                yield cb.equal(deptPath, context.getDeptId());
            }
            case DEPT_TREE -> {
                // no provider (an application without departments): nothing is in the tree, so no row is visible
                Set<Long> deptIds = deptTreeProvider.map(provider -> provider.resolveTree(context.getDeptId()))
                        .orElse(Set.of());
                if (deptIds.isEmpty()) {
                    yield denyAll(cb);
                }
                yield deptPath.in(deptIds);
            }
            case CUSTOM_DEFINE -> {
                Set<Long> deptIds = context.getCustomDeptIds();
                if (deptIds == null || deptIds.isEmpty()) {
                    yield denyAll(cb);
                }
                yield deptPath.in(deptIds);
            }
            case ONLY_SELF -> {
                if (context.getUserId() == null) {
                    yield denyAll(cb);
                }
                yield cb.equal(userPath, context.getUserId());
            }
            case ALL -> cb.conjunction();
            default -> denyAll(cb);
        };
    }

    private Predicate denyAll(CriteriaBuilder cb) {
        return cb.equal(cb.literal(1), 0);
    }
}
