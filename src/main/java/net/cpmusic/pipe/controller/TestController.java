package net.cpmusic.pipe.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.DownloadedItem;
import net.cpmusic.pipe.service.PipelineOrchestrator;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/pipe")
@RequiredArgsConstructor
public class TestController {

    private final PipelineOrchestrator orchestrator;

    public record DownloadRequest(@NotBlank String url) {}

    public record DownloadResponse(String status, List<String> downloaded) {
        static DownloadResponse ok(List<String> ids) {
            return new DownloadResponse("ok", ids);
        }
    }

    public record ErrorResponse(String status, String error) {
        static ErrorResponse of(String message) {
            return new ErrorResponse("error", message);
        }
    }

    @PostMapping("/download")
    public CompletableFuture<DownloadResponse> download(@Valid @RequestBody DownloadRequest request) {
        return orchestrator.processUrl(request.url())
                .thenApply(items -> DownloadResponse.ok(toIds(items)));
    }

    /**
     * Сюда попадают и синхронные исключения, и завершившиеся с ошибкой future:
     * Spring сам разворачивает CompletionException до реальной причины.
     * Ошибка пайплайна уже залогирована в оркестраторе, поэтому здесь не логируем повторно.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<@NonNull ErrorResponse> handleError(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ErrorResponse.of(ex.getMessage()));
    }

    private static List<String> toIds(List<DownloadedItem> items) {
        return items.stream()
                .map(item -> String.valueOf(item.getId()))
                .toList();
    }
}
