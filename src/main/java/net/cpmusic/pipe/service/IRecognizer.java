package net.cpmusic.pipe.service;

import net.cpmusic.pipe.entity.Source;
import net.cpmusic.pipe.util.PipeResult;
import org.jspecify.annotations.NonNull;

import java.util.concurrent.CompletableFuture;

public interface IRecognizer {

    @NonNull
    CompletableFuture<PipeResult<Source>> recognize(@NonNull String url);

}
