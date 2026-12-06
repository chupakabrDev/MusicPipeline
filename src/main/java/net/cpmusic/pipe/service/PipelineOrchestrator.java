package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.downloader.IDownloader;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.resolver.ResolverManager;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.LinkedList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineOrchestrator {

    private final IRecognizer recognizer;
    private final ResolverManager resolverManager;
    private final IDownloader downloader;

    public CompletableFuture<List<DownloadedItem>> processUrl(String url) {
        return CompletableFuture.completedFuture(url)
                .thenCompose(recognizer::recognize)
                .thenCompose(this::resolve)
                .thenCompose(this::downloadAll)
                .whenComplete((items, ex) -> logOutcome(url, items, ex));
    }

    // ---------- Stages ----------

    private CompletableFuture<Collection<? extends DownloadLinkData>> resolve(Source source) {
        return resolverManager.getResolver(source.getType()).resolve(source);
    }

    private CompletableFuture<List<DownloadedItem>> downloadAll(Collection<? extends DownloadLinkData> links) {
        var futures = links.stream()
                .map(this::downloadSafely)
                .collect(Collectors.toCollection(LinkedList::new));

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .thenApply(_ -> futures.stream()
                        .map(CompletableFuture::join)
                        .flatMap(Optional::stream)
                        .collect(Collectors.toCollection(LinkedList::new)));
    }

    private CompletableFuture<Optional<DownloadedItem>> downloadSafely(DownloadLinkData link) {
        return CompletableFuture.completedFuture(link)
                .thenCompose(downloader::download)
                .thenApply(Optional::of)
                .exceptionally(ex -> {
                    log.warn("Download failed for {}: {}", link, unwrap(ex).toString());
                    return Optional.empty();
                });
    }

    // ---------- Helpers ----------

    private void logOutcome(String url, List<DownloadedItem> items, Throwable ex) {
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
