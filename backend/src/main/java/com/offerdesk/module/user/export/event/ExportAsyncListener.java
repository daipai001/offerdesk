package com.offerdesk.module.user.export.event;

import com.offerdesk.module.user.export.service.ExportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 导出任务消费者。必须在独立 bean 中调用 ExportService，
 * 这样 @Async 才会生效，也不会和 ExportService 形成循环依赖。
 */
@Component
public class ExportAsyncListener {

    private static final Logger log = LoggerFactory.getLogger(ExportAsyncListener.class);

    private final ExportService exportService;

    public ExportAsyncListener(ExportService exportService) {
        this.exportService = exportService;
    }

    @Async("exportExecutor")
    @EventListener
    public void handle(ExportRequestedEvent event) {
        try {
            exportService.generate(event.userId(), event.taskId(), event.scope(), event.format());
        } catch (Exception ex) {
            // generate 内部已经负责把任务置为 FAILED，这里只兜底记录线程异常。
            log.error("export worker failed, task={}", event.taskId(), ex);
        }
    }
}
