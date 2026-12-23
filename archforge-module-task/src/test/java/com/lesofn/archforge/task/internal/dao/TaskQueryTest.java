package com.lesofn.archforge.task.internal.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lesofn.archforge.common.annotation.Query;
import com.lesofn.archforge.common.repository.BaseEntity;
import com.lesofn.archforge.task.api.domain.Task;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * {@code QueryHelp} resolves a condition to an entity attribute by name, at run time. Renaming an attribute of
 * {@link Task} without renaming the condition would only fail on the first request; this fails at build time.
 */
class TaskQueryTest {

    @Test
    void everyConditionNamesAnAttributeOfTask() {
        Set<String> attributes = Stream.of(Task.class, BaseEntity.class)
                .flatMap(type -> Arrays.stream(type.getDeclaredFields()))
                .map(Field::getName)
                .collect(Collectors.toSet());

        List<String> unknown = Arrays.stream(TaskQuery.class.getDeclaredFields())
                .filter(field -> field.isAnnotationPresent(Query.class))
                .map(field -> {
                    String propName = field.getAnnotation(Query.class).propName();
                    return propName.isEmpty() ? field.getName() : propName;
                })
                .filter(attribute -> !attributes.contains(attribute))
                .toList();

        assertEquals(List.of(), unknown);
    }
}
