package net.cpmusic.pipe.resolver;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.util.PipeResult;
import org.jspecify.annotations.NonNull;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

public interface IResolver {
    boolean supports(SourceType type);

    CompletableFuture<PipeResult<Collection<? extends DownloadLinkData>>> resolve(@NonNull Source source);

}
