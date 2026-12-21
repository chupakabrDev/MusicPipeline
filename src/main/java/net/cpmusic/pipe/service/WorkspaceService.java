package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.dto.ItemMetaResponseDto;
import net.cpmusic.pipe.dto.Mapping;
import net.cpmusic.pipe.dto.WorkspaceDto;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.ItemMeta;
import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.entity.WorkspaceStatus;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.repository.ItemMetaRepository;
import net.cpmusic.pipe.repository.SourceRepository;
import net.cpmusic.pipe.repository.WorkspaceRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private static final int MAX_PAGE_SIZE = 200;

    private final WorkspaceEventHub eventHub;
    private final TransactionTemplate transactionTemplate;
    private final DownloadLinkDataService downloadLinkDataService;

    private final SourceRepository sourceRepository;
    private final ItemMetaRepository itemMetaRepository;
    private final WorkspaceRepository workspaceRepository;
    private final DownloadLinkDataRepository downloadLinkDataRepository;

    // ---------- workspace ----------

    public WorkspaceDto getOrCreate(UUID subject) {
        log.debug("Getting or creating workspace for subject {}", subject);

        var workspace = workspaceRepository.findFirstByOwner(subject)
                .orElseGet(() -> createOrLoadExisting(subject));

        log.debug("Resolved workspace {} for subject {}", workspace.getId(), subject);
        return Mapping.toWorkspaceDto(workspace);
    }

    public WorkspaceDto findOwnedDto(Long wsId, UUID subject) {
        log.debug("Loading workspace {} for subject {}", wsId, subject);
        return Mapping.toWorkspaceDto(findOwned(wsId, subject));
    }

    @Transactional
    public Workspace startWork(Long wsId, UUID subject) {
        var ws = findOwned(wsId, subject);

        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.IDLE, WorkspaceStatus.BUSY) == 0) {
            log.warn("Start work rejected: workspace {} is not IDLE", wsId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the workspace is working");
        }

        ws.setStatus(WorkspaceStatus.BUSY);
        log.info("Workspace {} started work (IDLE -> BUSY), subject {}", wsId, subject);
        return ws;
    }

    // ---------- SSE ----------

    public SseEmitter subscribe(Long wsId, UUID subject, int page, int pageSize) {
        validatePage(page, pageSize);
        findOwned(wsId, subject);

        long from = (long) (page - 1) * pageSize;
        var pageable = PageRequest.of(page - 1, pageSize, Sort.by("id"));
        log.debug("Subscribing to events of workspace {}: page={}, pageSize={}, range=[{}, {})",
                wsId, page, pageSize, from, from + pageSize);

        var sub = eventHub.register(wsId, from, from + pageSize);

        var links = downloadLinkDataRepository
                .findSliceBySource_Workspace_IdAndSource_Workspace_Owner(wsId, subject, pageable);
        var ids = links.stream().map(DownloadLinkData::getId).toList();
        var items = itemMetaRepository.findAllByIdInAndOwner(ids, subject);

        log.debug("Sending initial page {} for workspace {}: {} link(s), {} item(s)",
                page, wsId, ids.size(), items.size());

        links.forEach(l -> eventHub.send(sub, WorkspaceEventHub.EventType.LINK_READY, Mapping.toLinkDataDto(l)));
        items.forEach(i -> eventHub.send(sub, WorkspaceEventHub.EventType.ITEM_READY, ItemMetaResponseDto.from(i)));

        boolean pageFull = items.size() == pageSize; // TODO чекать что все возможные item сохранены
        boolean working = workspaceRepository.existsByIdAndStatus(wsId, WorkspaceStatus.BUSY);

        if (pageFull
                || (!working && workspaceRepository.existsByIdAndStatus(wsId, WorkspaceStatus.READY))) {
            eventHub.complete(sub, WorkspaceEventHub.EventType.PAGE_DONE);
            log.debug("Completing page {} for workspace {} (pageFull={})", page, wsId, pageFull);
        } else if (!working) {
            eventHub.complete(sub, WorkspaceEventHub.EventType.CLOSED);
            log.debug("Closing SSE stream for page {} of workspace {}: no data being produced for subscribers",
                    page, wsId);
        } else {
            log.debug("Page {} for workspace {} is not complete, subscription stays open", page, wsId);
        }

        return sub.emitter();
    }

    public void onItemProcessed(Long wsId, ItemMeta item) {
        log.debug("Item {} processed in workspace {}", item.getId(), wsId);
        eventHub.publish(wsId, position(wsId, item.getId()),
                WorkspaceEventHub.EventType.ITEM_READY, ItemMetaResponseDto.from(item));
    }

    public void onLinkProcessed(Long wsId, DownloadLinkData link) {
        log.debug("Link {} processed in workspace {}", link.getId(), wsId);
        eventHub.publish(wsId, position(wsId, link.getId()),
                WorkspaceEventHub.EventType.LINK_READY, Mapping.toLinkDataDto(link));
    }

    public void onWorkFinished(Long wsId) {
        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.BUSY, WorkspaceStatus.READY) != 0) {
            log.info("Workspace {} finished work (BUSY -> READY)", wsId);
            eventHub.completeAll(wsId, WorkspaceEventHub.EventType.PAGE_DONE);
        } else {
            log.debug("Work finished for workspace {} ignored: status is not BUSY (cancelled or already finished)", wsId);
        }
    }

    public void onWorkFailed(Long wsId) {
        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.BUSY, WorkspaceStatus.CANCELLING) == 0) {
            log.debug("Work failure for workspace {} ignored: status is not BUSY", wsId);
            return;
        }
        log.info("Workspace {}: nothing was processed, cancelling", wsId);
        cleanup(wsId);
        eventHub.completeAll(wsId, WorkspaceEventHub.EventType.CLOSED);
    }

    public void commit(Long wsId, UUID subject) {
        var ws = findOwned(wsId, subject);
        log.info("Commit requested for workspace {} (status: {})", wsId, ws.getStatus());

        switch (ws.getStatus()) {
            case BUSY, CANCELLING -> {
                log.warn("Commit rejected for workspace {}: status {}", wsId, ws.getStatus());
                throw new ResponseStatusException(HttpStatus.CONFLICT, "workspace is working");
            }
            case IDLE -> {
                log.warn("Commit rejected for workspace {}: nothing to commit", wsId);
                throw new ResponseStatusException(HttpStatus.CONFLICT, "nothing to commit");
            }
            case READY -> {
                if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.READY, WorkspaceStatus.COMMITTING) == 0) {
                    log.warn("Commit rejected for workspace {}: concurrent commit in progress", wsId);
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "already committing");
                }
            }
            case COMMITTING -> {
                log.debug("Workspace {} is already COMMITTING, skipping", wsId);
                return;
            }
        }

        log.info("Workspace {} moved to COMMITTING (READY -> COMMITTING)", wsId);
        try {
            // если что-то кинет ошибку и действие не дойдет до setStatus(IDLE), то commiting зависнет
            cleanup(wsId);
            eventHub.completeAll(wsId, WorkspaceEventHub.EventType.CLOSED);
            // TODO
            //  send metadata to storage service
            //  move files to persist
            log.info("Workspace {} committed", wsId);
        } catch (RuntimeException e) {
            log.error("Commit failed for workspace {}, status may be stuck in COMMITTING", wsId, e);
            throw e;
        }
    }

    public void cancel(Long wsId, UUID subject) {
        findOwned(wsId, subject);
        log.info("Cancel requested for workspace {}", wsId);

        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.BUSY, WorkspaceStatus.CANCELLING) == 1
                || workspaceRepository.switchStatus(wsId, WorkspaceStatus.READY, WorkspaceStatus.CANCELLING) == 1
        ) {
            log.info("Workspace {} moved to CANCELLING, closing subscribers and cleaning up", wsId);
            cleanup(wsId);
            eventHub.completeAll(wsId, WorkspaceEventHub.EventType.CLOSED);
            log.info("Workspace {} cancelled", wsId);

            return;
        }

        if (workspaceRepository.existsByIdAndStatus(wsId, WorkspaceStatus.COMMITTING)) {
            log.warn("Cancel rejected for workspace {}: already committing", wsId);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already committing");
        }

        log.debug("Cancel for workspace {} was a no-op: nothing to cancel", wsId);
    }

    // ---------- internals ----------

    private void cleanup(Long wsId) {
        log.debug("Cleaning up workspace {}", wsId);

        transactionTemplate.executeWithoutResult(_ -> {
            downloadLinkDataService.deleteAll(wsId);              // сначала дочерние
            sourceRepository.deleteAllByWorkspaceId(wsId);        // потом source
            workspaceRepository.setStatusById(wsId, WorkspaceStatus.IDLE);
        });

        log.debug("Workspace {} cleaned up, status set to IDLE", wsId);
    }

    private long position(Long wsId, Long id) {
        return downloadLinkDataRepository.countBySource_Workspace_IdAndIdLessThan(wsId, id);
    }

    private Workspace createOrLoadExisting(UUID owner) {
        try {
            var ws = workspaceRepository.saveAndFlush(Workspace.builder().owner(owner).build());
            log.info("Created workspace {} for owner {}", ws.getId(), owner);
            return ws;
        } catch (DataIntegrityViolationException e) {
            log.debug("Workspace for owner {} already exists (concurrent creation), loading it", owner);
            return workspaceRepository.findFirstByOwner(owner).orElseThrow(() -> e);
        }
    }

    private static void validatePage(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            log.warn("Rejected page params: page={}, pageSize={} (max {})", page, pageSize, MAX_PAGE_SIZE);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad page params");
        }
    }

    private Workspace findOwned(Long id, UUID subject) {
        return workspaceRepository.findByIdAndOwner(id, subject)
                .orElseThrow(() -> {
                    log.warn("Workspace {} not found for subject {}", id, subject);
                    return new ResponseStatusException(
                            HttpStatus.NOT_FOUND, "workspace with id `%s` not found".formatted(id));
                });
    }
}
