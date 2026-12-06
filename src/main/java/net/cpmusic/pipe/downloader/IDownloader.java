package net.cpmusic.pipe.downloader;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.DownloadedItem;
import org.jspecify.annotations.NonNull;

import java.util.concurrent.CompletableFuture;

public interface IDownloader {

    @NonNull
    CompletableFuture<@NonNull DownloadedItem> download(@NonNull DownloadLinkData linkData);

}
