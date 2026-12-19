package net.cpmusic.pipe.pipeline;

import net.cpmusic.pipe.downloader.IDownloader;
import org.jspecify.annotations.NonNull;

import java.util.concurrent.CompletableFuture;

public interface ITagReader {

    @NonNull
    CompletableFuture<IDownloader.@NonNull Downloaded> read(IDownloader.@NonNull Downloaded downloaded);

}
