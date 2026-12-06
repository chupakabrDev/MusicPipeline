package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.repository.SourceRepository;
import net.cpmusic.pipe.util.PipeResult;
import net.cpmusic.pipe.util.PipelineError;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
public class Recognizer implements IRecognizer {
    private static final Pattern HITMO = Pattern.compile("^https://(?:[a-zA-Z0-9-]+\\.)+hitmo[a-zA-Z0-9-]*\\.[a-z]{2,}/.*");
    private static final Pattern YOUTUBE = Pattern.compile("^https://youtube.com/\\..*");

    private final SourceRepository sourceRepository;

    @Override
    public @NonNull CompletableFuture<PipeResult<Source>> recognize(@NonNull final String url) {
        return CompletableFuture.supplyAsync(() -> {
            SourceType type;

            if (HITMO.matcher(url).matches())
                type = SourceType.HITMO;
            else if (YOUTUBE.matcher(url).matches())
                type = SourceType.YOUTUBE;
            else return PipeResult.fail(new PipelineError.InvalidSourceUrlError(url));

            var source = Source.builder()
                    .type(type)
                    .url(url)
                    .build();

            return PipeResult.success(sourceRepository.save(source));
        });

    }

}
