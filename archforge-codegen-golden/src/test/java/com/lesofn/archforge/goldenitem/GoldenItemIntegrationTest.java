package com.lesofn.archforge.goldenitem;

import com.lesofn.archforge.goldenitem.api.dto.GoldenItemCreateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemUpdateRequest;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("slow")
@SpringBootTest(classes = GeneratedTestApplication.class)
@Testcontainers
@Transactional
class GoldenItemIntegrationTest {

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.dynamic.primary", () -> "master");
        registry.add("spring.datasource.dynamic.datasource.master.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.datasource.dynamic.datasource.master.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.dynamic.datasource.master.username", postgres::getUsername);
        registry.add("spring.datasource.dynamic.datasource.master.password", postgres::getPassword);
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "create-drop");
    }

    @Autowired
    private GoldenItemService service;

    @Test
    void shouldCreateAndFind() {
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
        Long id = service.create(request);
        assertThat(id).isNotNull();
        assertThat(service.detail(id)).isNotNull();
    }

    @Test
    void shouldUpdate() {
        GoldenItemCreateRequest create = new GoldenItemCreateRequest();
        create.setName("测试");
        create.setSummary("测试文本");
        create.setQuantity(1L);
        create.setPrice(new BigDecimal("1.00"));
        create.setActive(true);
        create.setDueDate(LocalDate.now(java.time.ZoneId.systemDefault()));
        create.setHappenedAt(LocalDateTime.now(java.time.ZoneId.systemDefault()));
        create.setState("OPEN");
        create.setPayload("{}");
        create.setExternalId(UUID.randomUUID());
        create.setSeenAt(OffsetDateTime.now(java.time.ZoneId.systemDefault()));
        create.setLabels(new String[] {
                "a", "b"
        });
        Long id = service.create(create);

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
        assertThat(service.update(update)).isTrue();
        assertThat(service.detail(id)).isNotNull();
    }

    @Test
    void shouldDelete() {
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
        Long id = service.create(request);
        assertThat(service.delete(id)).isTrue();
        assertThat(service.getById(id).isPresent()).isFalse();
    }
}
