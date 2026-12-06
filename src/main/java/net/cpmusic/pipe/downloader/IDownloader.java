package net.cpmusic.pipe.downloader;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.util.PipeResult;
import org.jspecify.annotations.NonNull;

import java.util.concurrent.CompletableFuture;

public interface IDownloader {

    @NonNull
    CompletableFuture<@NonNull PipeResult<DownloadedItem>> download(@NonNull DownloadLinkData linkData);

}
