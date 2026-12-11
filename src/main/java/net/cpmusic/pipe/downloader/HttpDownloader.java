package net.cpmusic.pipe.downloader;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.configuration.DownloadConfig;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.excpetion.PipeException;
import net.cpmusic.pipe.repository.DownloadedItemRepository;
import net.cpmusic.pipe.service.NetworkDispatcher;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class HttpDownloader implements IDownloader {

    private final DownloadConfig cfg;
    private final NetworkDispatcher dispatcher;
    private final DownloadedItemRepository itemRepository;
    private final HttpClient client;

    private final ExecutorService persistExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public HttpDownloader(DownloadConfig cfg,
                          NetworkDispatcher dispatcher,
                          DownloadedItemRepository itemRepository) {
        this.cfg = cfg;
        this.dispatcher = dispatcher;
        this.itemRepository = itemRepository;
        this.client = HttpClient.newBuilder()
                .connectTimeout(cfg.getConnectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build();
    }

    @Override
    @NonNull
    public CompletableFuture<@NonNull DownloadedItem> download(@NonNull DownloadLinkData item) {
        String groupId = item.getSource().getType().name(); // resolver создает DownloadLinkData поэтому lazy initialization нет
        return dispatcher.submitDownload(groupId, () -> fetch(item));
    }

    private CompletableFuture<DownloadedItem> fetch(DownloadLinkData item) {
        try {
            HttpRequest request = buildRequest(item);
            Path tmp = Files.createTempFile(Path.of(cfg.getDownloadDir()), "tmp-", ".part");

            return client.sendAsync(request, HttpResponse.BodyHandlers.ofFile(tmp))
                    .thenApplyAsync(response -> {
                        requireSuccess(response, item);
                        return persist(tmp, item);
                    }, persistExecutor)
                    .whenComplete((_, _) -> deleteQuietly(tmp));
        } catch (IOException | RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private HttpRequest buildRequest(DownloadLinkData item) {
        return HttpRequest.newBuilder()
                .uri(URI.create(item.getDownloadLink()))
                .timeout(cfg.getRequestTimeout())
                .GET()
                .build();
    }

    private void requireSuccess(HttpResponse<?> response, DownloadLinkData item) {
        var status = response.statusCode();
        if (status < 200 || status >= 300) {
            throw new PipeException(
                    "HTTP " + status + " for download url " + item.getDownloadLink());
        }
    }

    private DownloadedItem persist(Path tmp, DownloadLinkData item) {
        var saved = itemRepository.save(DownloadedItem.builder()
                .sourceType(item.getSource().getType())
                .build()
        );
        try {
            var target = Path.of(cfg.getDownloadDir()).resolve(String.valueOf(saved.getId()));
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return saved;
        } catch (IOException e) {
            itemRepository.delete(saved);
            throw new PipeException(
                    "IO exception on http download for " + item.getDownloadLink(), e);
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
