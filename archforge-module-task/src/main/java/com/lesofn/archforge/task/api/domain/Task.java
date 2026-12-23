package com.lesofn.archforge.task.api.domain;

import com.lesofn.archforge.common.repository.BaseEntity;
import com.lesofn.archforge.task.api.errors.TaskErrorCode;
import com.lesofn.archforge.task.api.errors.TaskException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.jspecify.annotations.Nullable;

/** A task and its lifecycle. State changes only through the methods below — there is no status setter. */
@Setter
@Getter
@ToString
@EqualsAndHashCode(of = "id", callSuper = false)
@NoArgsConstructor
@Entity
@Table(name = "task")
@SuppressWarnings("NullAway.Init") // JPA assigns @Id
public class Task extends BaseEntity<Task> {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String title;

    private @Nullable String description;

    /** The owner. */
    @Setter(AccessLevel.NONE)
    @Column(name = "uid", nullable = false)
    private long uid;

    /** The owner's department when the task was assigned; what department data scope filters on. */
    @Setter(AccessLevel.NONE)
    @Column(name = "dept_id")
    private @Nullable Long deptId;

    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    private TaskStatus status = TaskStatus.CREATED;

    @Setter(AccessLevel.NONE)
    @Version
    @Column(nullable = false)
    private Long version = 0L;

    public static Task create(String title, @Nullable String description, long uid, @Nullable Long deptId) {
        Task task = new Task();
        task.title = title;
        task.description = description;
        task.uid = uid;
        task.deptId = deptId;
        task.setDeleted(false);
        return task;
    }

    public void updateInfo(String title, @Nullable String description) {
        requireOpen();
        this.title = title;
        this.description = description;
    }

    public void start() {
        transition(TaskStatus.IN_PROGRESS);
    }

    public void complete() {
        transition(TaskStatus.COMPLETED);
    }

    public void cancel() {
        transition(TaskStatus.CANCELLED);
    }

    public void reassign(long newUid, @Nullable Long newDeptId) {
        requireOpen();
        this.uid = newUid;
        this.deptId = newDeptId;
    }

    public void softDelete() {
        requireOpen();
        setDeleted(true);
    }

    public boolean isDone() { return this.status == TaskStatus.COMPLETED || this.status == TaskStatus.CANCELLED; }

    private void requireOpen() {
        if (isDone()) {
            throw new TaskException(TaskErrorCode.TASK_ALREADY_DONE);
        }
    }

    private void transition(TaskStatus target) {
        if (!this.status.canTransitionTo(target)) {
            throw new TaskException(TaskErrorCode.TASK_STATUS_TRANSITION_INVALID, this.status, target);
        }
        this.status = target;
    }
}
