package net.cpmusic.pipe.controller;

import net.cpmusic.pipe.service.PipelineOrchestrator;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/pipe")
public class TestController {

    private final PipelineOrchestrator orchestrator;

    public TestController(PipelineOrchestrator orchestrator) {
        this.orchestrator = orchestrator;
    }

    public record DownloadRequest(String url) {}

    @PostMapping("/download")
    public CompletableFuture<ResponseEntity<@NonNull Map<String, Object>>> download(@RequestBody DownloadRequest request) {
        return orchestrator.processUrl(request.url()).thenApply(result -> {
            if (result.isFailure()) {
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body(Map.of("status", "error", "error", String.valueOf(result.error())));
            }
            List<String> ids = result.data().stream()
                    .map(item -> String.valueOf(item.getId()))
                    .toList();
            return ResponseEntity.ok(Map.of("status", "ok", "downloaded", ids));
        });
    }
}
