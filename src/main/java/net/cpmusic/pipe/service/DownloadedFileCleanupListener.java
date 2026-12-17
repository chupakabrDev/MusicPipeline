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
class DownloadedFileCleanupListener {
    private final DownloadConfig cfg;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(DownloadedFilesToDelete event) {
        for (var id : event.ids()) {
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

    public record DownloadedFilesToDelete(Long workspace, List<Long> ids) {
    }

}
