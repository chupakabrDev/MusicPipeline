package net.cpmusic.pipe.downloader;

import jakarta.annotation.PreDestroy;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.repository.DownloadedItemRepository;
import net.cpmusic.pipe.service.NetworkDispatcher;
import net.cpmusic.pipe.util.PipeResult;
import net.cpmusic.pipe.util.PipelineError;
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
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class HttpDownloader implements IDownloader {
    private static final Path DOWNLOAD_DIR = Path.of("download");

    private final NetworkDispatcher dispatcher;
    private final DownloadedItemRepository itemRepository;

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private final ExecutorService dbExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public HttpDownloader(NetworkDispatcher dispatcher, DownloadedItemRepository itemRepository) throws IOException {
        this.dispatcher = dispatcher;
        this.itemRepository = itemRepository;
        Files.createDirectories(DOWNLOAD_DIR);
    }

    @Override
    @NonNull
    public CompletableFuture<@NonNull PipeResult<DownloadedItem>> download(@NonNull DownloadLinkData item) {
        String groupId = item.getSource().getType().name();
        return dispatcher.submitDownload(groupId, () -> doDownload(item));
    }

    private CompletableFuture<PipeResult<DownloadedItem>> doDownload(DownloadLinkData item) {
        Path tmp = null;
        try {
            tmp = Files.createTempFile(DOWNLOAD_DIR, "tmp-", ".part");
            Path tmpFile = tmp; // для лямбд

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(item.getDownloadLink()))
                    .timeout(Duration.ofMinutes(2))
                    .GET()
                    .build();

            return client.sendAsync(request, HttpResponse.BodyHandlers.ofFile(tmpFile))
                    .thenApplyAsync(response -> saveResult(item, response.statusCode(), tmpFile), dbExecutor)
                    .handle((result, ex) -> {
                        PipeResult<DownloadedItem> r = (ex != null) ? PipeResult.fail(new PipelineError.UnknownError(ex)) : result;
                        if (r.isFailure()) deleteQuietly(tmpFile); // при успехе tmp уже переименован
                        return r;
                    });
        } catch (Throwable t) { // createTempFile, URI.create и т.п.
            if (tmp != null) deleteQuietly(tmp);
            return CompletableFuture.completedFuture(PipeResult.fail(new PipelineError.UnknownError(t)));
        }
    }

    /** Выполняется в dbExecutor: блокирующие БД и файловые операции. */
    private PipeResult<DownloadedItem> saveResult(DownloadLinkData item, int status, Path tmp) {
        if (status < 200 || status >= 300) {
            return PipeResult.fail(new PipelineError.DownloadError(status));
        }

        DownloadedItem saved = itemRepository.save(new DownloadedItem());
        try {
            Path target = DOWNLOAD_DIR.resolve(String.valueOf(saved.getId()));
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            return PipeResult.success(saved);
        } catch (IOException e) {
            itemRepository.delete(saved); // не оставляем запись без файла
            return PipeResult.fail(new PipelineError.DownloadIOError(e.getMessage()));
        }
    }

    private static Throwable unwrap(Throwable ex) {
        return (ex instanceof CompletionException && ex.getCause() != null) ? ex.getCause() : ex;
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    @PreDestroy
    void shutdown() {
        dbExecutor.shutdown();
    }
}
