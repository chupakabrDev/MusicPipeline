package net.cpmusic.pipe.pipeline;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.downloader.IDownloader;
import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.resolver.IResolver;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineOrchestrator {

    private final TagReader tagReader;
    private final IRecognizer recognizer;
    private final PipeFinder<IResolver> resolverFinder;
    private final PipeFinder<IDownloader> downloaderFinder;

    public CompletableFuture<Set<IDownloader.Downloaded>> processUrls(Workspace workspace, Set<String> urls) {
        var futures = urls.stream()
                .map(url -> processUrl(workspace, url))
                .toList();

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(_ -> futures.stream()
                        .flatMap(f -> f.join().stream())
                        .collect(Collectors.toSet()));
    }

    private CompletableFuture<Set<IDownloader.Downloaded>> processUrl(Workspace workspace, String url) {
        return CompletableFuture.completedFuture(url)
                .thenCompose(_ -> recognizer.recognize(workspace, url))
                .thenCompose(this::resolve)
                .thenCompose(this::downloadAll)
                .thenCompose(this::readTagsAll)
                .whenComplete((items, ex) -> logOutcome(url, items, ex));
    }

    // ---------- Stages ----------

    private CompletableFuture<Collection<? extends IResolver.Resolved>> resolve(IRecognizer.Recognized recognized) {
        return resolverFinder.get(recognized.type()).resolve(recognized);
    }

    private CompletableFuture<Set<IDownloader.Downloaded>> downloadAll(Collection<? extends IResolver.Resolved> resolved) {
        var futures = resolved.stream()
                .map(this::downloadSafely)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(_ -> futures.stream()
                        .map(CompletableFuture::join)
                        .flatMap(Optional::stream)
                        .collect(Collectors.toCollection(LinkedHashSet::new)));
    }

    private CompletableFuture<Optional<IDownloader.Downloaded>> downloadSafely(IResolver.Resolved resolved) {
        return CompletableFuture.completedFuture(resolved)
                .thenCompose(res -> downloaderFinder.get(res.prev().type()).download(res))
                .thenApply(Optional::of)
                .exceptionally(ex -> {
                    log.info("Download failed for {}", resolved.link(), unwrap(ex));
                    return Optional.empty();
                });
    }

    private CompletableFuture<Set<IDownloader.Downloaded>> readTagsAll(Collection<? extends IDownloader.Downloaded> downloaded) {
        var futures = downloaded.stream()
                .map(this::readTagsSafely)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(_ -> futures.stream()
                        .map(CompletableFuture::join)
                        .flatMap(Optional::stream)
                        .collect(Collectors.toCollection(LinkedHashSet::new))
                );
    }

    private CompletableFuture<Optional<IDownloader.Downloaded>> readTagsSafely(IDownloader.Downloaded downloaded) {
        return CompletableFuture.completedFuture(downloaded)
                .thenCompose(tagReader::read)
                .thenApply(Optional::of)
                .exceptionally(ex -> {
                    log.info("Read tags failed for {}", downloaded.downloadedId(), unwrap(ex));
                    return Optional.empty();
                });
    }

    // ---------- Helpers ----------

    private void logOutcome(String url, Set<IDownloader.Downloaded> items, Throwable ex) {
        if (ex != null) {
            log.error("Pipeline failed for url {}", url, unwrap(ex));
        } else {
            log.info("Pipeline finished for url {}: {} item(s) downloaded", url, items.size());
        }
    }

    private static Throwable unwrap(Throwable ex) {
        return (ex instanceof CompletionException && ex.getCause() != null) ? ex.getCause() : ex;
    }
}
