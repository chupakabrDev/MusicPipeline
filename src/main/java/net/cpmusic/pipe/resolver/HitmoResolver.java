package net.cpmusic.pipe.resolver;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.configuration.HitmoConfig;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.excpetion.PipeException;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class HitmoResolver implements IResolver {

    private final DownloadLinkDataRepository downloadLinkDataRepository;

    private final HitmoConfig cfg;

    @Override
    public boolean supports(SourceType type) {
        return type == SourceType.HITMO;
    }

    @Override
    public CompletableFuture<Collection<? extends DownloadLinkData>> resolve(@NonNull Source source) {
        return CompletableFuture.supplyAsync(() -> fetchLinks(source));
    }

    public Collection<? extends DownloadLinkData> fetchLinks(Source source) {
        var url = source.getUrl();
        var opt = getDataFromUrl(url);
        if (opt.isEmpty())
            throw new PipeException("invalid hitmo url");

        var urlData = opt.get();
        Collection<String> result;
        switch (urlData.type()) {
            case ARTIST -> result = fetchArtistLinks(urlData.host(), urlData.id());
            case ALBUM -> result = fetchAlbumLinks(urlData.host(), urlData.id());
            case SONG -> result = fetchSongLink(urlData.host(), urlData.id());
            default -> throw new IllegalStateException("there was no fetcher for " + urlData.type().name());
        }

        return result.stream()
                .map(link -> DownloadLinkData.builder()
                        .source(source)
                        .downloadLink(link)
                        .build()
                )
                .map(downloadLinkDataRepository::save)
                .collect(Collectors.toSet());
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
        try {
            return Jsoup.connect(url)
                    .userAgent(cfg.getUserAgent())
                    .headers(cfg.getHeaders())
                    .get();
        } catch (IOException e) {
            throw new PipeException("failed to execute a get request at " + url, e);
        }
    }

    private Optional<UrlData> getDataFromUrl(String url) {
        return toUrlData(parseUri(url));
    }

    private URI parseUri(String url) {
        try {
            return new URI(url);
        } catch (URISyntaxException _) {
            throw new PipeException("invalid hitmo url");
        }
    }

    private Optional<UrlData> toUrlData(URI uri) {
        var host = uri.getHost();
        var path = uri.getPath();

        if (host == null || path == null) {
            throw new PipeException("invalid hitmo url");
        }

        var segments = path.split("/");
        if (segments.length != 3) {
            throw new PipeException("invalid hitmo url");
        }

        return UrlType.byName(segments[1])
                .map(type -> new UrlData(host, type, segments[2]));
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

}
