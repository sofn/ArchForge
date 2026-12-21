package com.lesofn.archforge.goldenitem.api.domain;

import com.lesofn.archforge.common.repository.BaseEntity;
import com.lesofn.archforge.common.repository.converter.JsonbStringUserType;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemCreateRequest;
import com.lesofn.archforge.goldenitem.api.dto.GoldenItemUpdateRequest;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.Type;
import org.hibernate.type.SqlTypes;
import org.jspecify.annotations.Nullable;

@SuppressWarnings("NullAway.Init") // JPA assigns @Id
@Setter
@Getter
@ToString
@EqualsAndHashCode(of = "id", callSuper = false)
@NoArgsConstructor
@Entity
@Table(name = "meta_golden_item")
public class GoldenItem extends BaseEntity<GoldenItem> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, unique = true, length = 64)
    private String name;
    @Column(name = "summary", length = 2000)
    private @Nullable String summary;
    @Column(name = "quantity", nullable = false)
    private Long quantity;
    @Column(name = "price", precision = 10, scale = 2)
    private @Nullable BigDecimal price;
    @Column(name = "active")
    private @Nullable Boolean active;
    @Column(name = "due_date")
    private @Nullable LocalDate dueDate;
    @Column(name = "happened_at")
    private @Nullable LocalDateTime happenedAt;
    @Column(name = "state", nullable = false, length = 50)
    private String state;
    @Type(JsonbStringUserType.class)
    @Column(name = "payload", columnDefinition = "jsonb")
    private @Nullable String payload;
    @JdbcTypeCode(SqlTypes.UUID)
    @Column(name = "external_id")
    private @Nullable UUID externalId;
    @JdbcTypeCode(SqlTypes.TIMESTAMP_WITH_TIMEZONE)
    @Column(name = "seen_at")
    private @Nullable OffsetDateTime seenAt;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "labels")
    private @Nullable String[] labels;

    public static GoldenItem create(GoldenItemCreateRequest request) {
        GoldenItem entity = new GoldenItem();
        entity.updateFrom(request);
        entity.setDeleted(false);
        return entity;
    }

    public void updateFrom(GoldenItemCreateRequest request) {
        if (request.getName() != null) {
            this.name = request.getName();
        }
        if (request.getSummary() != null) {
            this.summary = request.getSummary();
        }
        if (request.getQuantity() != null) {
            this.quantity = request.getQuantity();
        }
        if (request.getPrice() != null) {
            this.price = request.getPrice();
        }
        if (request.getActive() != null) {
            this.active = request.getActive();
        }
        if (request.getDueDate() != null) {
            this.dueDate = request.getDueDate();
        }
        if (request.getHappenedAt() != null) {
            this.happenedAt = request.getHappenedAt();
        }
        if (request.getState() != null) {
            this.state = request.getState();
        }
        if (request.getPayload() != null) {
            this.payload = request.getPayload();
        }
        if (request.getExternalId() != null) {
            this.externalId = request.getExternalId();
        }
        if (request.getSeenAt() != null) {
            this.seenAt = request.getSeenAt();
        }
        if (request.getLabels() != null) {
            this.labels = request.getLabels();
        }
    }

    public void updateFrom(GoldenItemUpdateRequest request) {
        if (request.getName() != null) {
            this.name = request.getName();
        }
        if (request.getSummary() != null) {
            this.summary = request.getSummary();
        }
        if (request.getQuantity() != null) {
            this.quantity = request.getQuantity();
        }
        if (request.getPrice() != null) {
            this.price = request.getPrice();
        }
        if (request.getActive() != null) {
            this.active = request.getActive();
        }
        if (request.getDueDate() != null) {
            this.dueDate = request.getDueDate();
        }
        if (request.getHappenedAt() != null) {
            this.happenedAt = request.getHappenedAt();
        }
        if (request.getState() != null) {
            this.state = request.getState();
        }
        if (request.getPayload() != null) {
            this.payload = request.getPayload();
        }
        if (request.getExternalId() != null) {
            this.externalId = request.getExternalId();
        }
        if (request.getSeenAt() != null) {
            this.seenAt = request.getSeenAt();
        }
        if (request.getLabels() != null) {
            this.labels = request.getLabels();
        }
    }

    public void softDelete() {
        setDeleted(true);
    }
}
