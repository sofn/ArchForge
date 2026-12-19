package com.lesofn.archforge.server.admin.service.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.github.kagkarlsson.scheduler.exceptions.SerializationException;
import com.github.kagkarlsson.scheduler.task.schedule.Schedules;
import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.time.Duration;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.PriorityQueue;
import org.junit.jupiter.api.Test;

class PinnedLoaderJavaDeserializerTest {

    private final PinnedLoaderJavaDeserializer deserializer = new PinnedLoaderJavaDeserializer();

    @Test
    void deserializesJobInvocationDataWithCronFixedDelayAndDailySchedules() {
        JobInvocationData cronData = new JobInvocationData(1L, "demo-cron", "DEFAULT", "demoSchedulerJob", "helloWorld", null, Schedules
                .cron("0/30 * * * * *"));
        JobInvocationData decodedCron = deserializer.deserialize(
                JobInvocationData.class, deserializer.serialize(cronData));
        assertEquals(cronData.jobId(), decodedCron.jobId());
        assertEquals(cronData.beanName(), decodedCron.beanName());

        JobInvocationData fixedDelayData = new JobInvocationData(2L, "demo-fixed", "DEFAULT", "demoSchedulerJob", "printTime", "arg", Schedules
                .fixedDelay(Duration.ofSeconds(30)));
        JobInvocationData decodedFixed = deserializer.deserialize(
                JobInvocationData.class, deserializer.serialize(fixedDelayData));
        assertEquals("arg", decodedFixed.methodParams());

        JobInvocationData dailyData = new JobInvocationData(3L, "demo-daily", "DEFAULT", "demoSchedulerJob", "helloWorld", null, Schedules
                .daily(LocalTime.of(3, 0)));
        JobInvocationData decodedDaily = deserializer.deserialize(
                JobInvocationData.class, deserializer.serialize(dailyData));
        assertEquals(dailyData.jobName(), decodedDaily.jobName());
    }

    @Test
    void rejectsDisallowedClassesBeforeInstantiation() throws Exception {
        byte[] mapBytes = javaSerialize(new HashMap<String, String>());
        byte[] queueBytes = javaSerialize(new PriorityQueue<String>());

        assertThrows(SerializationException.class,
                () -> deserializer.deserialize(Object.class, mapBytes),
                "HashMap must be rejected by the deserialization allowlist");
        assertThrows(SerializationException.class,
                () -> deserializer.deserialize(Object.class, queueBytes),
                "PriorityQueue must be rejected by the deserialization allowlist");
    }

    private static byte[] javaSerialize(Object value) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
        }
        return bytes.toByteArray();
    }
}
