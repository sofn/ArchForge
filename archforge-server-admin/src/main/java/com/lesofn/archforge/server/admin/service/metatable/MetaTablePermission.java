package com.lesofn.archforge.server.admin.service.metatable;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Locale;

/** Admin runtime authorization against the tableCode argument; catalog reads filter every table separately. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface MetaTablePermission {

    Action value();

    boolean catalog() default false;

    enum Action {
        LIST,
        ADD,
        EDIT,
        REMOVE,
        IMPORT,
        EXPORT;

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }
}
