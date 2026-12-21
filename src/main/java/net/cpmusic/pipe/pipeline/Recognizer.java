package net.cpmusic.pipe.pipeline;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.excepetion.PipeException;
import net.cpmusic.pipe.repository.SourceRepository;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class Recognizer implements IRecognizer {
    private static final Pattern HITMO = Pattern.compile("^(?:[a-zA-Z0-9-]+\\.)*hitmo[a-zA-Z0-9-]*\\.[a-zA-Z]{2,}$");
    private static final String YOUTUBE = "youtube.com";

    private final SourceRepository sourceRepository;

    @Override
    public @NonNull CompletableFuture<Recognized> recognize(@NonNull Workspace workspace, @NonNull String url) {
        return CompletableFuture.supplyAsync(() -> {
            var uri = parseUri(url);
            var type = resolveSourceType(uri);

            var source = Source.builder()
                    .workspace(workspace)
                    .type(type)
                    .url(url)
                    .build();

            sourceRepository.save(source);

            return new Recognized(source.getId(), workspace.getId(), workspace.getOwner(), uri, type, url);
        });
    }

    private SourceType resolveSourceType(URI uri) {
        if (HITMO.matcher(uri.getHost()).matches())
            return SourceType.HITMO;

        if (YOUTUBE.equals(uri.getHost()))
            return SourceType.YOUTUBE;

        throw new PipeException("Failed to recognize url: " + uri);
    }

    private URI parseUri(String url) {
        try {
            var uri = new URI(url);
            if (uri.getPath() == null
                    || uri.getHost() == null
                    || !"https".equalsIgnoreCase(uri.getScheme())
            ) throw new PipeException("Invalid url: " + url);

            return uri;
        } catch (URISyntaxException e) {
            throw new PipeException("Invalid url: " + url, e);
        }
    }

}
