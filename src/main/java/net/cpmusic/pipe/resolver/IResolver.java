package net.cpmusic.pipe.resolver;

import net.cpmusic.pipe.pipeline.IRecognizer;
import net.cpmusic.pipe.pipeline.MusicPipe;
import org.jspecify.annotations.NonNull;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

public interface IResolver extends MusicPipe {

    CompletableFuture<Collection<? extends Resolved>> resolve(IRecognizer.@NonNull Recognized recognized);

    record Resolved(IRecognizer.Recognized prev, Long linkId, String link) {}

}
