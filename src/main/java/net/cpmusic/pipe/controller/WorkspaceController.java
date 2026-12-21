package net.cpmusic.pipe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.dto.DownloadRequest;
import net.cpmusic.pipe.dto.WorkspaceDto;
import net.cpmusic.pipe.pipeline.PipelineOrchestrator;
import net.cpmusic.pipe.service.WorkspaceService;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@Slf4j
@RestController
@RequestMapping("/api/pipe/workspace")
@RequiredArgsConstructor
public class WorkspaceController {

    private final PipelineOrchestrator orchestrator;
    private final WorkspaceService workspaceService;

    @PostMapping
    public ResponseEntity<@NonNull WorkspaceDto> create(@AuthenticationPrincipal Jwt jwt) {
        var subject = Util.subject(jwt);
        log.debug("POST workspace: subject={}", subject);

        var ws = workspaceService.getOrCreate(subject);

        return ResponseEntity.ok(ws);
    }

    @GetMapping("/{id}")
    public ResponseEntity<@NonNull WorkspaceDto> get(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        var subject = Util.subject(jwt);
        log.debug("GET workspace: id={}, subject={}", id, subject);

        var ws = workspaceService.findOwnedDto(id, subject);

        return ResponseEntity.ok(ws);
    }

    @PostMapping("/{id}/work")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void work(@PathVariable("id") Long id,
                     @Valid @RequestBody DownloadRequest request,
                     @AuthenticationPrincipal Jwt jwt
    ) {
        var subject = Util.subject(jwt);
        log.info("Work requested: workspace={}, urls={}, subject={}", id, request.urls().size(), subject);

        var ws = workspaceService.startWork(id, subject);

        orchestrator.processUrls(ws, request.urls());
        log.debug("Pipeline dispatched asynchronously for workspace {}", id);
    }

    @GetMapping(path = "/{id}/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public ResponseEntity<SseEmitter> events(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "5") int pageSize,
            @AuthenticationPrincipal Jwt jwt
    ) {
        var subject = Util.subject(jwt);
        log.debug("SSE events requested: workspace={}, page={}, pageSize={}", id, page, pageSize);

        var emitter = workspaceService.subscribe(id, subject, page, pageSize);

        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(emitter);
    }

    @PatchMapping("/{id}/commit")
    public void commit(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        log.debug("PATCH commit: workspace={}", id);
        workspaceService.commit(id, Util.subject(jwt));
    }

    @PatchMapping("/{id}/cancel")
    public void cancel(
            @PathVariable Long id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        log.debug("PATCH cancel: workspace={}", id);
        workspaceService.cancel(id, Util.subject(jwt));
    }

}

