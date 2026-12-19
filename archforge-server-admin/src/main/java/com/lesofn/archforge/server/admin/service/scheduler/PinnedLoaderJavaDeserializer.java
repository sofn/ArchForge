package com.lesofn.archforge.server.admin.service.scheduler;

import com.github.kagkarlsson.scheduler.exceptions.SerializationException;
import com.github.kagkarlsson.scheduler.serializer.Serializer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InvalidClassException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.ObjectStreamClass;
import java.util.Set;

/**
 * Java-serialization reader for {@code scheduled_tasks.task_data} rows written
 * before the switch to JSON. {@code ObjectInputStream.resolveClass} resolves
 * names against whatever loader the worker thread happens to see — under
 * DevTools restarts that yields a different {@code JobInvocationData} class
 * than the cast site's, hence {@code ClassCastException: cannot cast X to X}.
 * Pinning resolution to the loader that loaded {@link JobInvocationData} (the
 * current restart loader) makes every legacy row readable again.
 *
 * <p>
 * Deserialization is restricted by both an {@link ObjectInputFilter} (bounding
 * depth, references, and array size) and an explicit class allowlist covering
 * only {@link JobInvocationData} and its db-scheduler {@code Schedule} value
 * graph.
 *
 * <p>
 * Only ever used as the fallback deserializer inside {@code
 * SerializerWithFallbackDeserializers} — new writes are JSON and never reach
 * {@link #serialize}.
 */
final class PinnedLoaderJavaDeserializer implements Serializer {

    private static final int MAX_DEPTH = 16;
    private static final long MAX_REFERENCES = 256L;
    private static final long MAX_ARRAY_LENGTH = 256L;

    private static final Set<String> ALLOWED_EXACT_CLASSES = Set.of(
            JobInvocationData.class.getName(),
            "java.lang.Boolean",
            "java.lang.Enum",
            "java.lang.Integer",
            "java.lang.Long",
            "java.lang.Number",
            "java.lang.String",
            "java.util.ArrayList",
            "java.util.BitSet",
            "java.util.Collections$UnmodifiableList",
            "java.util.Collections$UnmodifiableRandomAccessList",
            "java.util.Collections$UnmodifiableCollection");

    private static final Set<String> ALLOWED_PREFIXES = Set.of(
            "com.github.kagkarlsson.scheduler.task.schedule.",
            "java.time.");

    private final ClassLoader classLoader = JobInvocationData.class.getClassLoader();

    @Override
    public byte[] serialize(Object data) {
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(data);
            out.flush();
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new SerializationException("Failed to serialize object", e);
        }
    }

    @Override
    public <T> T deserialize(Class<T> clazz, byte[] serializedData) {
        try (ObjectInputStream in = new ObjectInputStream(new ByteArrayInputStream(serializedData)) {
            @Override
            protected Class<?> resolveClass(ObjectStreamClass desc) throws IOException, ClassNotFoundException {
                String name = desc.getName();
                if (!isAllowedClassName(name)) {
                    throw new InvalidClassException(name, "Class not allowed for scheduler deserialization");
                }
                return Class.forName(name, false, classLoader);
            }
        }) {
            in.setObjectInputFilter(PinnedLoaderJavaDeserializer::filterClass);
            return clazz.cast(in.readObject());
        } catch (IOException | ClassNotFoundException e) {
            throw new SerializationException("Failed to deserialize object", e);
        }
    }

    private static ObjectInputFilter.Status filterClass(ObjectInputFilter.FilterInfo info) {
        if (info.depth() > MAX_DEPTH || info.references() > MAX_REFERENCES || info.arrayLength() > MAX_ARRAY_LENGTH) {
            return ObjectInputFilter.Status.REJECTED;
        }
        Class<?> serialClass = info.serialClass();
        if (serialClass == null) {
            return ObjectInputFilter.Status.UNDECIDED;
        }
        if (serialClass == Object[].class) {
            // ArrayList.readObject calls ObjectInputStream.checkArray(Object[].class, size);
            // each element's concrete class is still checked individually by this filter.
            return ObjectInputFilter.Status.ALLOWED;
        }
        Class<?> target = serialClass;
        while (target.isArray()) {
            target = target.getComponentType();
        }
        if (target.isPrimitive() || isAllowedClassName(target.getName())) {
            return ObjectInputFilter.Status.ALLOWED;
        }
        return ObjectInputFilter.Status.REJECTED;
    }

    private static boolean isAllowedClassName(String name) {
        if (ALLOWED_EXACT_CLASSES.contains(name)) {
            return true;
        }
        for (String prefix : ALLOWED_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
