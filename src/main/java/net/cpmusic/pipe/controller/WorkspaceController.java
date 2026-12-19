package net.cpmusic.pipe.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.dto.DownloadRequest;
import net.cpmusic.pipe.dto.WorkspaceDto;
import net.cpmusic.pipe.pipeline.PipelineOrchestrator;
import net.cpmusic.pipe.service.WorkspaceService;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pipe/workspace")
@RequiredArgsConstructor
public class WorkspaceController {

    private final PipelineOrchestrator orchestrator;
    private final WorkspaceService workspaceService;

    @PostMapping
    public ResponseEntity<@NonNull WorkspaceDto> create(@AuthenticationPrincipal Jwt jwt) {
        var ws = workspaceService.getOrCreate(Util.subject(jwt));

        return ResponseEntity.ok(ws);
    }

    @GetMapping("/{id}")
    public ResponseEntity<@NonNull WorkspaceDto> get(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        var ws = workspaceService.findOwnedDto(id, Util.subject(jwt));

        return ResponseEntity.ok(ws);
    }

    @PostMapping("/{id}/work")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void work(@PathVariable("id") Long id,
                     @Valid @RequestBody DownloadRequest request,
                     @AuthenticationPrincipal Jwt jwt) {
        var ws = workspaceService.startWork(id, Util.subject(jwt));

        orchestrator.processUrls(ws, request.urls());
    }


}
