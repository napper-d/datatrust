package com.example.datatrust.common;

/**
 * JMS 队列名常量。生产与消费双方都引用这里，避免字符串漂移。
 */
public final class QueueNames {

    public static final String RUN_QUEUE = "quality.run.queue";
    public static final String RUN_DLQ = "quality.run.dlq";

    private QueueNames() {
    }
}
