package net.cpmusic.pipe.pipeline;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

@Component
public class NetworkDispatcher {

    private final Semaphore globalSlots;
    private final Map<String, Queue<Runnable>> pipelineQueues;
    private final ExecutorService downloadExecutor;

    public NetworkDispatcher(@Value("${download-slots}") Integer slots) {
        this.globalSlots = new Semaphore(slots);
        this.pipelineQueues = new LinkedHashMap<>();
        this.downloadExecutor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public <T> CompletableFuture<T> submitDownload(String groupId, Supplier<CompletableFuture<T>> task) {
        CompletableFuture<T> resultFuture = new CompletableFuture<>();

        Runnable job = () -> {
            CompletableFuture<T> f;
            try {
                f = task.get();
            } catch (Throwable t) {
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
