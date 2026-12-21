package net.cpmusic.pipe.pipeline;

import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.entity.Workspace;
import org.jspecify.annotations.NonNull;

import java.net.URI;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface IRecognizer {

    @NonNull
    CompletableFuture<@NonNull Recognized> recognize(@NonNull Workspace workspace, @NonNull String url);

    record Recognized(Long sourceId, Long wsId, UUID ownerId, URI uri, SourceType type, String url) {}

}
