package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.downloader.IDownloader;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.resolver.ResolverManager;
import net.cpmusic.pipe.util.PipeResult;
import net.cpmusic.pipe.util.PipelineError;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Function;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineOrchestrator {

    private final IRecognizer recognizer;
    private final ResolverManager resolverManager;
    private final IDownloader downloader;

    /** Не блокирует поток. Возвращаемый future можно игнорировать или использовать в тестах. */
    public CompletableFuture<PipeResult<Collection<? extends DownloadedItem>>> processUrl(String url) {
        // 1. Recognizer
        CompletableFuture<PipeResult<Source>> recognized = recognizer.recognize(url);

        // 2. Resolver
        var resolved = andThen(recognized, source -> {
            var resolver = resolverManager.getResolver(source.getType());
            if (resolver.isSuccess())
                return resolver.data().resolve(source);

            return CompletableFuture.completedFuture(resolver.errorCast());
        });

        // 3. Downloader
        var downloaded = andThen(resolved, this::downloadAll);

        // Страховка: любое неожиданное исключение (баг в getResolver и т.п.) превращаем в fail,
        // чтобы наружу всегда приходил PipeResult, а не упавший future
        return downloaded
                .exceptionally( ex -> PipeResult.fail(new PipelineError.UnknownError(ex)) )
                .whenComplete((result, ex) -> {
                    if (result.isFailure()) {
                        log.error("Pipeline failed for url {}: {}", url, result.error());
                    }
                });
    }

    private CompletableFuture<PipeResult<Collection<? extends DownloadedItem>>> downloadAll(Collection<? extends DownloadLinkData> items) {
        List<CompletableFuture<PipeResult<DownloadedItem>>> futures = items.stream()
                .map(downloader::download) // каждый item уходит в Dispatcher
                .toList();

        // downloader по контракту не роняет future, поэтому allOf дождётся всех
        return CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                .thenApply(v -> {
                    List<DownloadedItem> ok = new ArrayList<>();
                    for (var f : futures) {
                        PipeResult<DownloadedItem> r = f.join(); // уже завершён, не блокирует
                        if (r.isSuccess()) ok.add(r.data());
                        else log.warn("Download failed: {}", r.error());
                    }
                    return PipeResult.success(ok);
                });
    }

    /** Аналог flatMap для CompletableFuture<PipeResult<T>>: при fail следующий этап пропускается. */
    private static <T, R> CompletableFuture<PipeResult<R>> andThen(
            CompletableFuture<PipeResult<T>> future,
            Function<T, CompletableFuture<PipeResult<R>>> next) {
        return future.thenCompose(r -> r.isFailure()
                ? CompletableFuture.completedFuture(r.errorCast())
                : next.apply(r.data()));
    }

    private static Throwable unwrap(Throwable ex) {
        return (ex instanceof CompletionException && ex.getCause() != null) ? ex.getCause() : ex;
    }
}
