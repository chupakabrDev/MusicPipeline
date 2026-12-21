package net.cpmusic.pipe.resolver;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.configuration.HitmoConfig;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.excepetion.PipeException;
import net.cpmusic.pipe.pipeline.IRecognizer;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.repository.SourceRepository;
import net.cpmusic.pipe.repository.WorkspaceLinkCheckRepository;
import net.cpmusic.pipe.service.WorkspaceService;
import org.jsoup.HttpStatusException;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.URI;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class HitmoResolver implements IResolver {

    private final HitmoConfig cfg;
    private final HitmoLimiter limiter;
    private final WorkspaceService workspaceService;
    private final TransactionTemplate transactionTemplate;

    private final SourceRepository sourceRepository;
    private final DownloadLinkDataRepository downloadLinkDataRepository;
    private final WorkspaceLinkCheckRepository workspaceLinkCheckRepository;

    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    @Override
    public boolean supports(SourceType type) {
        return type == SourceType.HITMO;
    }

    @Override
    public CompletableFuture<Collection<? extends Resolved>> resolve(IRecognizer.@NonNull Recognized recognized) {
        return CompletableFuture.supplyAsync(() -> fetchLinks(recognized), executor);
    }

    private Collection<? extends Resolved> fetchLinks(IRecognizer.Recognized recognized) {
        var urlData = getDataFromUri(recognized.uri());

        Collection<String> links = switch (urlData.type()) {
            case ARTIST -> fetchArtistLinks(urlData.host(), urlData.id());
            case ALBUM  -> fetchAlbumLinks(urlData.host(), urlData.id());
            case SONG   -> fetchSongLink(urlData.host(), urlData.id());
        };

        return transactionTemplate.execute(_ -> {
            var source = sourceRepository.findById(recognized.sourceId())
                    .orElseThrow(() -> new CancellationException("source deleted"));

            var workspace = source.getWorkspace();

            return links.stream()
                    .filter(link -> workspaceLinkCheckRepository.claim(workspace, link) == 1)
                    .map(link -> {
                        var data = downloadLinkDataRepository.save(DownloadLinkData.builder()
                                .source(source)
                                .downloadLink(link)
                                .build());
                        workspaceLinkCheckRepository.attach(workspace, link, data);
                        workspaceService.onLinkProcessed(recognized.wsId(), data);

                        return new Resolved(recognized, data.getId(), data.getDownloadLink());
                    })
                    .collect(Collectors.toSet());
        });
    }

    private Collection<String> fetchArtistLinks(String host, String id) {
        String baseUrl = "https://%s/artist/%s".formatted(host, id);
        Set<String> links = new LinkedHashSet<>();

        for (int offset = 0; ; offset += cfg.getPageSize()) {
            if (!links.addAll(fetchLinks(pageUrl(baseUrl, offset), cfg.getDownloadLinkSelector())))
                break;
        }

        return links;
    }

    private Collection<String> fetchAlbumLinks(String host, String id) {
        return fetchLinks("https://%s/album/%s".formatted(host, id), cfg.getDownloadLinkSelector());
    }

    private Collection<String> fetchSongLink(String host, String id) {
        var links = fetchLinks(
                "https://%s/song/%s".formatted(host, id),
                "div.content-inner " + cfg.getDownloadLinkSelector());

        return Set.of(links.iterator().next());
    }

    private Set<String> fetchLinks(String url, String selector) {
        var result = new LinkedHashSet<String>();
        for (var element : connect(url).select(selector))
            result.add(element.absUrl("href"));

        if (result.isEmpty())
            throw new PipeException("there were no download links at " + url);

        return result;
    }

    private String pageUrl(String baseUrl, int offset) {
        return offset == 0 ? baseUrl : "%s/start/%d".formatted(baseUrl, offset);
    }

    private Document connect(String url) {
        for (int attempt = 0; ; attempt++) {
            try {
                return limiter.resolveCall(() -> Jsoup.connect(url)
                        .userAgent(cfg.getUserAgent())
                        .headers(cfg.getHeaders())
                        .proxy(new Proxy(Proxy.Type.SOCKS,
                                new InetSocketAddress(cfg.getProxyHost(), cfg.getProxyPort())))
                        .get());
            } catch (HttpStatusException e) {
                if (e.getStatusCode() == 429 && attempt < 3) {
                    limiter.backoff(Duration.ofSeconds(2L << attempt));
                    continue;
                }
                throw new PipeException("http " + e.getStatusCode() + " at " + url, e);
            } catch (IOException e) {
                throw new PipeException("failed to execute a get request at " + url, e);
            }
        }
    }

    private UrlData getDataFromUri(URI uri) {
        var segments = uri.getPath().split("/");
        if (segments.length != 3)
            throw new PipeException("invalid hitmo url");

        return UrlType.byName(segments[1])
                .map(type -> new UrlData(uri.getHost(), type, segments[2]))
                .orElseThrow(() -> new PipeException("invalid hitmo url"));
    }

    private enum UrlType {
        ARTIST, SONG, ALBUM;

        public static Optional<UrlType> byName(String name) {
            return Arrays.stream(values())
                    .filter(type -> type.name().equalsIgnoreCase(name))
                    .findFirst();
        }
    }

    private record UrlData(String host, UrlType type, String id) {
    }

    @Component
    private static class HitmoLimiter {
        @FunctionalInterface
        public interface IoSupplier<T> {
            T get() throws IOException;
        }

        private final Semaphore resolveSlots;
        private final long intervalNanos;
        private long nextAllowed = System.nanoTime();   // под synchronized

        public HitmoLimiter(HitmoConfig cfg) {
            resolveSlots = new Semaphore(cfg.getMaxRequests());
            intervalNanos = cfg.getPeriod().toNanos();
        }

        public <T> T resolveCall(IoSupplier<T> action) throws IOException {
            try {
                resolveSlots.acquire();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new PipeException("Thread interrupted while waiting for resolve slot", e);
            }

            try {
                awaitTurn();
                return action.get();
            } finally {
                resolveSlots.release();
            }
        }

        public void awaitTurn() {
            long wait;
            synchronized (this) {                       // только арифметика
                long now = System.nanoTime();
                long start = Math.max(now, nextAllowed);
                nextAllowed = start + intervalNanos;
                wait = start - now;
            }
            if (wait > 0) {
                try {
                    Thread.sleep(Duration.ofNanos(wait));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new PipeException("interrupted while waiting for rate limit", e);
                }
            }
        }

        public synchronized void backoff(Duration d) {
            nextAllowed = Math.max(nextAllowed, System.nanoTime() + d.toNanos());
        }
    }

}
