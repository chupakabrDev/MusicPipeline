package net.cpmusic.pipe.pipeline;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.downloader.IDownloader;
import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.excepetion.PipeException;
import net.cpmusic.pipe.resolver.IResolver;
import net.cpmusic.pipe.service.DownloadLinkDataService;
import net.cpmusic.pipe.service.WorkspaceService;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PipelineOrchestrator {

    private final TagReader tagReader;
    private final IRecognizer recognizer;
    private final PipeFinder<IResolver> resolverFinder;
    private final PipeFinder<IDownloader> downloaderFinder;

    private final WorkspaceService workspaceService;
    private final DownloadLinkDataService linkDataService;

    private final ExecutorService cleanupExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public CompletableFuture<Set<IDownloader.Downloaded>> processUrls(Workspace workspace, Set<String> urls) {
        log.info("Pipeline started for workspace {}: {} url(s)", workspace.getId(), urls.size());

        var futures = urls.stream()
                .map(url -> processUrl(workspace, url))
                .toList();

        return CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new))
                .whenComplete((_, _) -> finishWork(workspace.getId(), futures))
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

    private void finishWork(Long wsId, List<CompletableFuture<Set<IDownloader.Downloaded>>> futures) {
        boolean anySucceeded = futures.stream()
                .anyMatch(f -> !f.isCompletedExceptionally() && !f.join().isEmpty());

        try {
            if (anySucceeded) {
                workspaceService.onWorkFinished(wsId);
            } else {
                workspaceService.onWorkFailed(wsId);
            }
        } catch (RuntimeException e) {
            log.error("Failed to finish work for workspace {}", wsId, e);
        }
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
                .exceptionallyCompose(ex -> {
                    var cause = unwrap(ex);
                    log.info("Download failed for {}", resolved.link(), cause);
                    return discardLink(resolved.linkId(), cause)
                            .thenApply(_ -> Optional.empty());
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
                .exceptionallyCompose(ex -> {
                    var cause = unwrap(ex);
                    log.info("Read tags failed for {}", downloaded.downloadedId(), cause);
                    return discardLink(downloaded.prev().linkId(), cause)
                            .thenApply(_ -> Optional.empty());
                });
    }

    // ---------- Helpers ----------

    private CompletableFuture<Void> discardLink(Long linkId, Throwable cause) {
        if (cause instanceof CancellationException) {
            log.debug("Link {} not discarded: pipeline was cancelled", linkId);
            return CompletableFuture.completedFuture(null);
        }

        log.debug("Discarding link {} due to {}", linkId, cause.getClass().getSimpleName());

        return CompletableFuture
                .runAsync(() -> {
                    linkDataService.delete(linkId);
                    log.debug("Link {} removed", linkId);
                }, cleanupExecutor)
                .exceptionally(e -> {
                    log.warn("Failed to remove link data {} after error", linkId, unwrap(e));
                    return null;
                });
    }

    private void logOutcome(String url, Set<IDownloader.Downloaded> items, Throwable ex) {
        if (ex != null) {
            ex = unwrap(ex);
            if (ex instanceof CancellationException || ex instanceof PipeException) {
                log.info("Pipeline failed for url {}: {}", url, unwrap(ex).getMessage());
            } else log.error("Pipeline failed for url {}", url, unwrap(ex));
        } else {
            log.info("Pipeline finished for url {}: {} item(s) downloaded", url, items.size());
        }
    }

    private static Throwable unwrap(Throwable ex) {
        return (ex instanceof CompletionException && ex.getCause() != null) ? ex.getCause() : ex;
    }

    @PreDestroy
    void shutdown() {
        cleanupExecutor.shutdown();
    }

}
