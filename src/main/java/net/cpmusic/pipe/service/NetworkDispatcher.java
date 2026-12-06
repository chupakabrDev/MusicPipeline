package net.cpmusic.pipe.service;


import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;

@Component
public class NetworkDispatcher {
    private final Semaphore globalSlots = new Semaphore(20);
    private final Map<String, Queue<Runnable>> pipelineQueues = new LinkedHashMap<>();
    private final ExecutorService downloadExecutor = Executors.newFixedThreadPool(10);

    public <T> CompletableFuture<T> submitDownload(String groupId, Supplier<CompletableFuture<T>> task) {
        CompletableFuture<T> resultFuture = new CompletableFuture<>();

        Runnable job = () -> {
            CompletableFuture<T> f;
            try {
                f = task.get();
            } catch (Throwable t) {          // синхронное исключение
                f = CompletableFuture.failedFuture(t);
            }
            f.whenComplete((res, ex) -> {
                globalSlots.release();
                if (ex != null) resultFuture.completeExceptionally(ex);
                else resultFuture.complete(res);
                scheduleNext();
            });
        };

        synchronized (this) {
            pipelineQueues.computeIfAbsent(groupId, _ -> new ArrayDeque<>()).add(job);
        }
        scheduleNext();
        return resultFuture;
    }

    private synchronized void scheduleNext() {
        boolean scheduled = true;
        while (scheduled && !pipelineQueues.isEmpty()) {
            scheduled = false;
            var it = pipelineQueues.entrySet().iterator();
            while (it.hasNext() && globalSlots.tryAcquire()) {
                var queue = it.next().getValue();
                Runnable job = queue.poll();
                if (queue.isEmpty()) it.remove();
                downloadExecutor.execute(job);
                scheduled = true;
            }
        }
    }

    @PreDestroy
    void shutdown() { downloadExecutor.shutdown(); }
}
