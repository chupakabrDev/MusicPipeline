package net.cpmusic.pipe.downloader;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import net.cpmusic.pipe.configuration.DownloadConfig;
import net.cpmusic.pipe.configuration.HitmoConfig;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.excepetion.PipeException;
import net.cpmusic.pipe.pipeline.NetworkDispatcher;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.repository.DownloadedItemRepository;
import net.cpmusic.pipe.resolver.IResolver;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@Component
public class HttpDownloader implements IDownloader {

    private final OkHttpClient client;
    private final DownloadConfig cfg;
    private final HitmoConfig hitmoCfg;
    private final NetworkDispatcher dispatcher;
    private final TransactionTemplate transactionTemplate;
    private final DownloadedItemRepository itemRepository;
    private final DownloadLinkDataRepository linkRepository;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public HttpDownloader(DownloadConfig cfg,
                          HitmoConfig hitmoCfg,
                          NetworkDispatcher dispatcher,
                          DownloadedItemRepository itemRepository,
                          TransactionTemplate transactionTemplate,
                          DownloadLinkDataRepository linkRepository) {
        this.cfg = cfg;
        this.hitmoCfg = hitmoCfg;
        this.dispatcher = dispatcher;
        this.itemRepository = itemRepository;
        this.transactionTemplate = transactionTemplate;
        this.linkRepository = linkRepository;
        this.client = buildClient(cfg);
    }

    @Override
    public boolean supports(SourceType type) {
        return type == SourceType.HITMO;
    }

    @Override
    @NonNull
    public CompletableFuture<@NonNull Downloaded> download(IResolver.@NonNull Resolved resolved) {
        if (!linkRepository.existsById(resolved.linkId()))
            return CompletableFuture.failedFuture(new CancellationException("link deleted"));

        var groupId = resolved.prev().type().name();
        return dispatcher.submitDownload(groupId,
                () -> CompletableFuture.supplyAsync(() -> downloadAndPersist(resolved), executor));
    }

    private Downloaded downloadAndPersist(IResolver.Resolved resolved) {
        Path tmp = null;
        try {
            tmp = createTempFile(resolved);
            fetchTo(resolved.link(), resolved.prev().uri(), tmp);
            return persist(tmp, resolved);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            // после успешного переноса tmp уже не существует
            if (tmp != null) deleteQuietly(tmp);
        }
    }

    private Path createTempFile(IResolver.Resolved resolved) throws IOException {
        var dir = Path.of(cfg.getDownloadDir(), resolved.prev().ownerId().toString());
        Files.createDirectories(dir);
        return Files.createTempFile(dir, "tmp-", ".part");
    }

    private void fetchTo(String url, URI referer, Path target) throws IOException {
        var builder = new Request.Builder().url(url);

        hitmoCfg.getHeaders().forEach(builder::header);

        var request = builder
                .header("User-Agent", hitmoCfg.getUserAgent())
                .header("Referer", referer.toString())
                .header("Accept", "*/*")
                .removeHeader("Accept-Encoding")
                .build();

        try (var response = client.newCall(request).execute()) {
            requireAudio(response, url);

            long bytes = Files.copy(response.body().byteStream(), target,
                    StandardCopyOption.REPLACE_EXISTING);
            if (bytes == 0) {
                throw new PipeException("Empty response for download url " + url);
            }
        }
    }

    private static void requireAudio(Response response, String url) {
        if (!response.isSuccessful()) {
            throw new PipeException("HTTP " + response.code() + " for download url " + url);
        }
        // капча или страница блокировки часто приходят с кодом 200
        var contentType = response.body().contentType();
        if (contentType != null && "text".equalsIgnoreCase(contentType.type())) {
            throw new PipeException("Unexpected content type " + contentType + " for download url " + url);
        }
    }

    /** Создаёт запись и переносит файл: если перенос не удался, запись откатывается. */
    private Downloaded persist(Path tmp, IResolver.Resolved resolved) {
        Path[] moved = new Path[1];
        try {
            return transactionTemplate.execute(_ -> {
                var item = createItem(resolved.linkId());
                moved[0] = move(tmp, tmp.resolveSibling(item.getId() + ".mp3"));
                return new Downloaded(resolved, item.getId(), moved[0]);
            });
        } catch (RuntimeException e) {
            // перенос прошёл, но коммит упал
            if (moved[0] != null) deleteQuietly(moved[0]);
            throw e;
        }
    }

    private DownloadedItem createItem(Long linkId) {
        var link = linkRepository.findForShareById(linkId)
                .orElseThrow(() -> new CancellationException("link deleted"));

        return itemRepository.save(DownloadedItem.builder()
                .downloadLinkData(link)
                .build());
    }

    private Path move(Path source, Path target) {
        try {
            return Files.move(source, target);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // best-effort cleanup
        }
    }

    private OkHttpClient buildClient(DownloadConfig cfg) {
        var proxyAddress = InetSocketAddress.createUnresolved(hitmoCfg.getProxyHost(), hitmoCfg.getProxyPort());

        return new OkHttpClient.Builder()
                .connectTimeout(cfg.getConnectTimeout())
                .readTimeout(cfg.getRequestTimeout())
                .proxy(new Proxy(Proxy.Type.SOCKS, proxyAddress))
                .build();
    }

    @PostConstruct
    void createDownloadDir() throws IOException {
        Files.createDirectories(Path.of(cfg.getDownloadDir()));
    }

    @PreDestroy
    void shutdown() {
        client.dispatcher().cancelAll();
        executor.close(); // дожидаемся, пока задачи уберут временные файлы
        client.connectionPool().evictAll();
    }
}