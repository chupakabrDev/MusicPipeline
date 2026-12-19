package net.cpmusic.pipe.downloader;

import net.cpmusic.pipe.pipeline.MusicPipe;
import net.cpmusic.pipe.resolver.IResolver;
import org.jspecify.annotations.NonNull;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

public interface IDownloader extends MusicPipe {

    @NonNull
    CompletableFuture<@NonNull Downloaded> download(IResolver.@NonNull Resolved resolved);

    record Downloaded(IResolver.Resolved prev, Long downloadedId, Path file) {}

}
