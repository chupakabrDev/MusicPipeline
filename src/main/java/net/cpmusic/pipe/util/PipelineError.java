package net.cpmusic.pipe.util;

import net.cpmusic.pipe.entity.SourceType;

public sealed interface PipelineError permits
        PipelineError.InvalidSourceUrlError, PipelineError.ResolverNotFoundError,
        PipelineError.UrlParseError, PipelineError.DownloadError,
        PipelineError.DownloadIOError, PipelineError.UnknownError
{

    record InvalidSourceUrlError(String url) implements PipelineError {
    }

    record ResolverNotFoundError(SourceType type) implements PipelineError {
    }

    record UrlParseError(String url) implements PipelineError {
    }

    record DownloadError(int status) implements PipelineError {
    }

    record DownloadIOError(String msg) implements PipelineError {
    }

    record UnknownError(Throwable cuse) implements PipelineError {
    }

}
