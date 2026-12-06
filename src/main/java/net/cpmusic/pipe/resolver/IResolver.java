package net.cpmusic.pipe.resolver;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.entity.SourceType;
import org.jspecify.annotations.NonNull;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

public interface IResolver {
    boolean supports(SourceType type);

    CompletableFuture<Collection<? extends DownloadLinkData>> resolve(@NonNull Source source);

}
