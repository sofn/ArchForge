package ${packageBase};

import ${packageBase}.api.dto.${entityName}CreateRequest;
import ${packageBase}.api.dto.${entityName}UpdateRequest;
import ${packageBase}.api.dto.${entityName}ListRequest;
import ${packageBase}.internal.dao.${entityName}Repository;
import com.lesofn.archforge.common.auth.DataScopeEnum;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContext;
import com.lesofn.archforge.infrastructure.security.datascope.DataScopeContextHolder;
import com.lesofn.archforge.infrastructure.frame.context.RequestContext;
import com.lesofn.archforge.infrastructure.frame.context.ScopedValueContext;
import ${packageBase}.internal.service.${entityName}Service;
<#list imports as imp>
import ${imp};
</#list>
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
class ${entityName}IntegrationTest {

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
    private ${entityName}Service service;

    @Autowired
    private ${entityName}Repository repository;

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
        ${packageBase}.api.domain.${entityName} entity = repository.findById(id).orElseThrow();
        entity.set${ownerField?cap_first}(321L);
        repository.saveAndFlush(entity);
        ScopedValueContext.runInScope(new RequestContext("scope-test"), () -> {
            DataScopeContextHolder.set(DataScopeContext.builder().dataScope(DataScopeEnum.ONLY_SELF).userId(654L).build());
            try {
                assertThat(service.list(new ${entityName}ListRequest()).getList()).isEmpty();
                assertThat(service.getById(id)).isEmpty();
                assertThatThrownBy(() -> service.detail(id)).isInstanceOf(${packageBase}.api.errors.${entityName}Exception.class);
                assertThatThrownBy(() -> service.update(updateRequest(id))).isInstanceOf(${packageBase}.api.errors.${entityName}Exception.class);
            } finally {
                DataScopeContextHolder.clear();
            }
        });
        assertThat(service.detail(id)).isNotNull();
    }

<#if keywordColumns?size gt 0 && columns?filter(col -> col.unique && col.fieldName != keywordColumns[0].fieldName)?size == 0>
    @Test
    void treatsSearchWildcardsAsLiteralCharacters() {
        ${entityName}CreateRequest literal = createRequest();
        literal.set${keywordColumns[0].fieldName?cap_first}("literal%_!");
        Long id = service.create(literal);
        ${entityName}CreateRequest other = createRequest();
        other.set${keywordColumns[0].fieldName?cap_first}("literalX");
        service.create(other);
        ${entityName}ListRequest search = new ${entityName}ListRequest();
        search.setKeyword("%_!");
        assertThat(service.list(search).getList()).extracting(${packageBase}.api.dto.${entityName}Response::getId)
                .containsExactly(id);
    }

</#if>
    private static ${entityName}CreateRequest createRequest() {
        ${entityName}CreateRequest request = new ${entityName}CreateRequest();
<#list columns as col>
        request.set${col.fieldName?cap_first}(${col.javaDefaultValue});
</#list>
        return request;
    }

    private static ${entityName}UpdateRequest updateRequest(Long id) {
        ${entityName}UpdateRequest update = new ${entityName}UpdateRequest();
        update.setId(id);
<#list columns as col>
        update.set${col.fieldName?cap_first}(${col.javaDefaultValue});
</#list>
        return update;
    }
}
