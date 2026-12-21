package net.cpmusic.pipe.downloader;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import net.cpmusic.pipe.configuration.DownloadConfig;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.excepetion.PipeException;
import net.cpmusic.pipe.pipeline.NetworkDispatcher;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.repository.DownloadedItemRepository;
import net.cpmusic.pipe.resolver.IResolver;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class HttpDownloader implements IDownloader {

    private final HttpClient client;
    private final DownloadConfig cfg;
    private final NetworkDispatcher dispatcher;
    private final TransactionTemplate transactionTemplate;

    private final DownloadedItemRepository itemRepository;
    private final DownloadLinkDataRepository downloadLinkDataRepository;

    private final ExecutorService persistExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public HttpDownloader(DownloadConfig cfg,
                          NetworkDispatcher dispatcher,
                          DownloadedItemRepository itemRepository,
                          TransactionTemplate transactionTemplate,
                          DownloadLinkDataRepository downloadLinkDataRepository) {
        this.cfg = cfg;
        this.dispatcher = dispatcher;
        this.itemRepository = itemRepository;
        this.client = HttpClient.newBuilder()
                .connectTimeout(cfg.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
        this.transactionTemplate = transactionTemplate;
        this.downloadLinkDataRepository = downloadLinkDataRepository;
    }

    @Override
    @NonNull
    public CompletableFuture<@NonNull Downloaded> download(IResolver.@NonNull Resolved resolved) {
        if (!downloadLinkDataRepository.existsById(resolved.linkId()))
            return CompletableFuture.failedFuture(new CancellationException());

        var groupId = resolved.prev().type().name();
        return dispatcher.submitDownload(groupId, () -> fetch(resolved));
    }

    @Override
    public boolean supports(SourceType type) {
        return type == SourceType.HITMO;
    }

    private CompletableFuture<Downloaded> fetch(IResolver.Resolved resolved) {
        try {
            var dir = Path.of(cfg.getDownloadDir())
                    .resolve(resolved.prev().ownerId().toString());
            Files.createDirectories(dir);

            var tmp = Files.createTempFile(dir, "tmp-", ".part");
            var request = buildRequest(resolved.link());

            return client.sendAsync(request, HttpResponse.BodyHandlers.ofFile(tmp))
                    .thenApplyAsync(response -> {
                        requireSuccess(response, resolved);
                        return persist(tmp, resolved);
                    }, persistExecutor)
                    .whenComplete((_, _) -> deleteQuietly(tmp));
        } catch (IOException | RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private HttpRequest buildRequest(String link) {
        return HttpRequest.newBuilder()
                .uri(URI.create(link))
                .timeout(cfg.getRequestTimeout())
                .GET()
                .build();
    }

    private void requireSuccess(HttpResponse<?> response, IResolver.Resolved resolved) {
        var status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new PipeException(
                    "HTTP " + status + " for download url " + resolved.link());
        }
    }

    private Downloaded persist(Path tmp, IResolver.Resolved resolved) {
        var item = createItem(resolved.linkId());
        var path = moveFile(tmp, item);

        return new Downloaded(resolved, item.getId(), path);
    }

    private DownloadedItem createItem(Long linkId) {
        return transactionTemplate.execute(_ -> {
            var link = downloadLinkDataRepository.findForShareById(linkId)
                    .orElseThrow(() -> new CancellationException("link deleted"));

            return itemRepository.save(DownloadedItem.builder()
                    .downloadLinkData(link)
                    .build());
        });
    }

    private Path moveFile(Path tmp, DownloadedItem item) {
        var target = tmp.resolveSibling(String.valueOf(item.getId()) + ".mp3");
        try {
            return Files.move(tmp, target);
        } catch (IOException e) {
            itemRepository.deleteById(item.getId());
            throw new UncheckedIOException(e);
        }
    }


    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // best-effort cleanup
        }
    }

    @PostConstruct
    void createDir() throws IOException {
        Files.createDirectories(Path.of(cfg.getDownloadDir()));
    }

    @PreDestroy
    void shutdown() {
        persistExecutor.shutdown();
    }
}
