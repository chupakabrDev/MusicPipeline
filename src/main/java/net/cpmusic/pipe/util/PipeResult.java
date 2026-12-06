package net.cpmusic.pipe.util;

import org.jspecify.annotations.NonNull;

import java.util.function.Function;

public record PipeResult<T>(T data, PipelineError error) {
    public boolean isSuccess() {
        return error == null;
    }

    public boolean isFailure() {
        return error != null;
    }

    public <R> PipeResult<R> flatMap(Function<T, PipeResult<R>> mapper) {
        if (isFailure()) return new PipeResult<>(null, this.error);
        return mapper.apply(data);
    }

    public <R> PipeResult<R> errorCast() {
        if (isSuccess())
            throw new IllegalStateException("errorCast() on successful result");

        return new PipeResult<>(null, error);
    }

    public static <T> PipeResult<T> success(@NonNull T data) {
        return new PipeResult<>(data, null);
    }

    public static <T> PipeResult<T> fail(@NonNull PipelineError error) {
        return new PipeResult<>(null, error);
    }

}
