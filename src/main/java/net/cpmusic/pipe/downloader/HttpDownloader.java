package net.cpmusic.pipe.downloader;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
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
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
@RequiredArgsConstructor
public class HttpDownloader implements IDownloader {

    private static final Path DOWNLOAD_DIR = Path.of("download");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration REQUEST_TIMEOUT = Duration.ofMinutes(2);

    private final NetworkDispatcher dispatcher;
    private final DownloadedItemRepository itemRepository;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ExecutorService persistExecutor = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    @NonNull
    public CompletableFuture<@NonNull DownloadedItem> download(@NonNull DownloadLinkData item) {
        String groupId = item.getSource().getType().name(); // resolver создает DownloadLinkData поэтому lazy initialization нет
        return dispatcher.submitDownload(groupId, () -> fetch(item));
    }

    private CompletableFuture<DownloadedItem> fetch(DownloadLinkData item) {
        try {
            HttpRequest request = buildRequest(item);
            Path tmp = Files.createTempFile(DOWNLOAD_DIR, "tmp-", ".part");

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

    private static HttpRequest buildRequest(DownloadLinkData item) {
        return HttpRequest.newBuilder()
                .uri(URI.create(item.getDownloadLink()))
                .timeout(REQUEST_TIMEOUT)
                .GET()
                .build();
    }

    private static void requireSuccess(HttpResponse<?> response, DownloadLinkData item) {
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
            var target = DOWNLOAD_DIR.resolve(String.valueOf(saved.getId()));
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
        Files.createDirectories(DOWNLOAD_DIR);
    }

    @PreDestroy
    void shutdown() {
        persistExecutor.shutdown();
    }
}
