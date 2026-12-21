package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.configuration.DownloadConfig;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
class LinkDeletionCleanupListener {
    private final DownloadConfig cfg;
    private final WorkspaceEventHub eventHub;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(LinkDownloadedFilesRemovalEvent event) {
        for (var id : event.linkIds()) {
            try {
                var path = Path.of(cfg.getDownloadDir())
                        .resolve(event.workspace.toString())
                        .resolve(id + ".mp3");

                Files.deleteIfExists(path);
            } catch (IOException e) {
                log.warn("file for remove not found {}", id, e);
            }
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onLinkDelete(LinkDeletedEvent event) {
        eventHub.publish(event.workspaceId(), event.linkId(),
                WorkspaceEventHub.EventType.ITEM_DELETE, event.linkId());
    }

    public record LinkDownloadedFilesRemovalEvent(Long workspace, List<Long> linkIds) {
    }

    public record LinkDeletedEvent(Long workspaceId, Long linkId) {
    }

}
