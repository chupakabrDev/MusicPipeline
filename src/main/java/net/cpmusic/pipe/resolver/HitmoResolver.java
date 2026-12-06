package net.cpmusic.pipe.resolver;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.util.PipeResult;
import net.cpmusic.pipe.util.PipelineError;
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

//log test db flyway

@Component
@RequiredArgsConstructor
public class HitmoResolver implements IResolver {
    public static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    public static final Map<String, String> HEADERS = Map.of(
            "Accept-Language", "ru-RU,ru;q=0.9,en-US;q=0.8,en;q=0.7"
    );

    private final DownloadLinkDataRepository downloadLinkDataRepository;

    @Override
    public boolean supports(SourceType type) {
        return type == SourceType.HITMO;
    }

    @Override
    public CompletableFuture<PipeResult<Collection<? extends DownloadLinkData>>> resolve(@NonNull Source source) {
        return CompletableFuture.supplyAsync(() -> fetchLinks(source));
    }

    public PipeResult<Collection<? extends DownloadLinkData>> fetchLinks(Source source) {
        var url = source.getUrl();
        var opt = getDataFromUrl(url);
        if (opt.isEmpty())
            return PipeResult.fail(new PipelineError.InvalidSourceUrlError(url));

        var urlData = opt.get();
        PipeResult<Collection<String>> result;
        switch (urlData.type()) {
            case ARTIST -> result = fetchArtistLinks(urlData.host(), urlData.id());
            case ALBUM -> result = fetchAlbumLinks(urlData.host(), urlData.id());
            case SONG -> result = fetchSongLink(urlData.host(), urlData.id());
            default -> {
                return PipeResult.fail(new PipelineError.InvalidSourceUrlError(url));
            }
        }

        if (result.isFailure())
            return result.errorCast();

        var links = result.data().stream()
                .map(link -> DownloadLinkData.builder()
                        .source(source)
                        .downloadLink(link)
                        .build()
                )
                .map(downloadLinkDataRepository::save)
                .collect(Collectors.toSet());

        return PipeResult.success(links);
    }

    private PipeResult<Collection<String>> fetchArtistLinks(String host, String id) {
        int offset = 0;
        String prevFirst = null;
        final String url = "https://%s/artist/%s".formatted(host, id);
        String dynamicUrl = url;

        Set<String> result = new HashSet<>();
        while (true) {
            var doc = connect(dynamicUrl);
            if (doc.isEmpty())
                return PipeResult.fail(new PipelineError.UrlParseError(url));

            var elements = doc.get().select("a.track__download-btn");
            if (elements.isEmpty())
                return PipeResult.fail(new PipelineError.UrlParseError(url));

            var first = elements.getFirst().absUrl("href");
            if (first.equals(prevFirst)) break;

            elements.forEach(el -> {
                var href = el.absUrl("href");
                result.add(href);
            });

            prevFirst = first;
            offset += 48;
            dynamicUrl = url + "/start/" + offset;
        }

        return PipeResult.success(result);
    }

    private PipeResult<Collection<String>> fetchAlbumLinks(String host, String id) {
        var url = "https://%s/album/%s".formatted(host, id);

        return connect(url)
                .map(doc -> {
                    var elements = doc.select("a.track__download-btn");
                    if (elements.isEmpty())
                        return PipeResult.<Collection<String>>fail(new PipelineError.UrlParseError(url));

                    return PipeResult.<Collection<String>>success(
                            elements.stream()
                                    .map(el -> el.absUrl("href"))
                                    .collect(Collectors.toSet())
                    );
                })
                .orElseGet(() -> PipeResult.fail(new PipelineError.UrlParseError(url)));
    }

    private PipeResult<Collection<String>> fetchSongLink(String host, String id) {
        String url = "https://%s/song/%s".formatted(host, id);

        return connect(url)
                .map(doc -> {
                    var elements = doc.select("div.content-inner a.track__download-btn");
                    if (elements.isEmpty())
                        return PipeResult.<Collection<String>>fail(new PipelineError.UrlParseError(url));

                    var href = elements.getFirst().absUrl("href");
                    return PipeResult.<Collection<String>>success(List.of(href));
                })
                .orElseGet(() -> PipeResult.fail(new PipelineError.UrlParseError(url)));
    }

    private Optional<Document> connect(String url) {
        try {
            return Optional.of(Jsoup.connect(url)
                    .userAgent(USER_AGENT)
                    .headers(HEADERS)
                    .get()
            );
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private Optional<UrlData> getDataFromUrl(String url) {
        try {
            var uri = new URI(url);
            var path = uri.getPath();
            var host = uri.getHost();

            if (path == null || host == null)
                return Optional.empty();

            var segments = path.split("/");

            if (segments.length >= 3) {
                var type = segments[1];
                var id = segments[2];

                return UrlType.byName(type)
                        .map(t -> new UrlData(host, t, id));
            }
        } catch (URISyntaxException _) {
            return Optional.empty();
        }


        return Optional.empty();
    }

    private enum UrlType {
        ARTIST,
        SONG,
        ALBUM;

        public static Optional<UrlType> byName(String name) {
            for (var val : values()) {
                if (val.name().equalsIgnoreCase(name)) return Optional.of(val);
            }

            return Optional.empty();
        }
    }

    private record UrlData(String host, UrlType type, String id) {
    }

}
