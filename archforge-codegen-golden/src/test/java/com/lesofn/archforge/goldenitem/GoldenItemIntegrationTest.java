package com.lesofn.archforge.goldenitem;

import com.lesofn.archforge.goldenitem.api.dto.GoldenItemCreateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemUpdateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemListRequest;
import com.lesofn.archforge.goldenitem.internal.dao.GoldenItemRepository;
import com.lesofn.archforge.common.auth.DataScopeEnum;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContext;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContextHolder;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import com.lesofn.archforge.goldenitem.internal.service.GoldenItemService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("slow")
@SpringBootTest(classes = GeneratedTestApplication.class)
@Testcontainers
@Transactional
class GoldenItemIntegrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Container
    static GenericContainer<?> redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine"))
            .withExposedPorts(6379);

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.dynamic.primary", () -> "master");
        registry.add("spring.datasource.dynamic.datasource.master.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.datasource.dynamic.datasource.master.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.dynamic.datasource.master.username", postgres::getUsername);
        registry.add("spring.datasource.dynamic.datasource.master.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
    }

    @Autowired
    private GoldenItemService service;

    @Autowired
    private GoldenItemRepository repository;

    @Test
    void shouldCreateAndFind() {
        Long id = service.create(createRequest());
        assertThat(id).isNotNull();
        assertThat(service.detail(id)).isNotNull();
    }

    @Test
    void shouldUpdate() {
        Long id = service.create(createRequest());
        assertThat(service.update(updateRequest(id))).isTrue();
        assertThat(service.detail(id)).isNotNull();
    }

    @Test
    void shouldDelete() {
        Long id = service.create(createRequest());
        assertThat(service.delete(id)).isTrue();
        assertThat(service.getById(id).isPresent()).isFalse();
    }

    @Test
    void keepsDetailAndUpdatesInsideTheSameScopeAsTheList() throws Exception {
        Long id = service.create(createRequest());
        com.lesofn.archforge.goldenitem.api.domain.GoldenItem entity = repository.findById(id).orElseThrow();
        entity.setCreatorId(321L);
        repository.saveAndFlush(entity);
        ScopedValueContext.runInScope(new RequestContext("scope-test"), () -> {
            DataScopeContextHolder.set(DataScopeContext.builder().dataScope(DataScopeEnum.ONLY_SELF).userId(654L).build());
            try {
                assertThat(service.list(new GoldenItemListRequest()).getList()).isEmpty();
                assertThat(service.getById(id)).isEmpty();
                assertThatThrownBy(() -> service.detail(id)).isInstanceOf(
                        com.lesofn.archforge.goldenitem.api.errors.GoldenItemException.class);
                assertThatThrownBy(() -> service.update(updateRequest(id))).isInstanceOf(
                        com.lesofn.archforge.goldenitem.api.errors.GoldenItemException.class);
            } finally {
                DataScopeContextHolder.clear();
            }
        });
        assertThat(service.detail(id)).isNotNull();
    }

    @Test
    void treatsSearchWildcardsAsLiteralCharacters() {
        GoldenItemCreateRequest literal = createRequest();
        literal.setName("literal%_!");
        Long id = service.create(literal);
        GoldenItemCreateRequest other = createRequest();
        other.setName("literalX");
        service.create(other);
        GoldenItemListRequest search = new GoldenItemListRequest();
        search.setKeyword("%_!");
        assertThat(service.list(search).getList()).extracting(com.lesofn.archforge.goldenitem.api.dto.GoldenItemResponse::getId)
                .containsExactly(id);
    }

    private static GoldenItemCreateRequest createRequest() {
        GoldenItemCreateRequest request = new GoldenItemCreateRequest();
        request.setName("测试");
        request.setSummary("测试文本");
        request.setQuantity(1L);
        request.setPrice(new BigDecimal("1.00"));
        request.setActive(true);
        request.setDueDate(LocalDate.now(java.time.ZoneId.systemDefault()));
        request.setHappenedAt(LocalDateTime.now(java.time.ZoneId.systemDefault()));
        request.setState("OPEN");
        request.setPayload("{}");
        request.setExternalId(UUID.randomUUID());
        request.setSeenAt(OffsetDateTime.now(java.time.ZoneId.systemDefault()));
        request.setLabels(new String[] {
                "a", "b"
        });
        return request;
    }

    private static GoldenItemUpdateRequest updateRequest(Long id) {
        GoldenItemUpdateRequest update = new GoldenItemUpdateRequest();
        update.setId(id);
        update.setName("测试");
        update.setSummary("测试文本");
        update.setQuantity(1L);
        update.setPrice(new BigDecimal("1.00"));
        update.setActive(true);
        update.setDueDate(LocalDate.now(java.time.ZoneId.systemDefault()));
        update.setHappenedAt(LocalDateTime.now(java.time.ZoneId.systemDefault()));
        update.setState("OPEN");
        update.setPayload("{}");
        update.setExternalId(UUID.randomUUID());
        update.setSeenAt(OffsetDateTime.now(java.time.ZoneId.systemDefault()));
        update.setLabels(new String[] {
                "a", "b"
        });
        return update;
    }
}
