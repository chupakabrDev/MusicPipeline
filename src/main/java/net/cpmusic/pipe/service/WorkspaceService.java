package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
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
        var workspace = workspaceRepository.findFirstByOwner(subject)
                .orElseGet(() -> createOrLoadExisting(subject));
        return Mapping.toWorkspaceDto(workspace);
    }

    public WorkspaceDto findOwnedDto(Long wsId, UUID subject) {
        return Mapping.toWorkspaceDto(findOwned(wsId, subject));
    }

    @Transactional
    public Workspace startWork(Long wsId, UUID subject) {
        var ws = findOwned(wsId, subject);

        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.IDLE, WorkspaceStatus.BUSY) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the workspace is working");
        }

        ws.setStatus(WorkspaceStatus.BUSY);
        return ws;
    }

    // ---------- SSE ----------

    public SseEmitter subscribe(Long wsId, UUID subject, int page, int pageSize) {
        validatePage(page, pageSize);
        findOwned(wsId, subject);

        long from = (long) (page - 1) * pageSize;
        var pageable = PageRequest.of(page - 1, pageSize, Sort.by("id"));

        var sub = eventHub.register(wsId, from, from + pageSize);

        var links = downloadLinkDataRepository
                .findSliceBySource_Workspace_IdAndSource_Workspace_Owner(wsId, subject, pageable);
        var ids = links.stream().map(DownloadLinkData::getId).toList();
        var items = itemMetaRepository.findAllByIdInAndOwner(ids, subject);

        links.forEach(l -> eventHub.send(sub, WorkspaceEventHub.EventType.LINK_READY, Mapping.toLinkDataDto(l)));
        items.forEach(i -> eventHub.send(sub, WorkspaceEventHub.EventType.ITEM_READY, ItemMetaResponseDto.from(i)));

        boolean pageFull = items.size() == pageSize; // TODO чекать что все возможные item сохранены
        if (pageFull || workspaceRepository.existsByIdAndStatus(wsId, WorkspaceStatus.READY))
            eventHub.complete(sub, WorkspaceEventHub.EventType.PAGE_DONE);

        return sub.emitter();
    }

    public void onItemProcessed(Long wsId, ItemMeta item) {
        eventHub.publish(wsId, position(wsId, item.getId()),
                WorkspaceEventHub.EventType.ITEM_READY, ItemMetaResponseDto.from(item));
    }

    public void onLinkProcessed(Long wsId, DownloadLinkData link) {
        eventHub.publish(wsId, position(wsId, link.getId()),
                WorkspaceEventHub.EventType.LINK_READY, Mapping.toLinkDataDto(link));
    }

    public void onWorkFinished(Long wsId) {
        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.BUSY, WorkspaceStatus.READY) != 0) {
            eventHub.completeAll(wsId, WorkspaceEventHub.EventType.PAGE_DONE);
        }
    }

    public void commit(Long wsId, UUID subject) {
        var ws = findOwned(wsId, subject);

        switch (ws.getStatus()) {
            case BUSY, CANCELLING -> throw new ResponseStatusException(HttpStatus.CONFLICT, "workspace is working");
            case IDLE -> throw new ResponseStatusException(HttpStatus.CONFLICT, "nothing to commit");
            case READY -> {
                if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.READY, WorkspaceStatus.COMMITTING) == 0)
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "already committing");
            }
            case COMMITTING -> {
                return;
            }
        }

        // если что-то кинет ошибку и действие не дойдет до setStatus(IDLE), то commiting зависнет
        eventHub.completeAll(wsId, WorkspaceEventHub.EventType.CLOSED);
        // TODO
        //  send metadata to storage service
        //  move files to persist
        cleanup(wsId);
    }

    public void cancel(Long wsId, UUID subject) {
        findOwned(wsId, subject);

        if (workspaceRepository.switchStatus(wsId, WorkspaceStatus.BUSY, WorkspaceStatus.CANCELLING) == 1
                || workspaceRepository.switchStatus(wsId, WorkspaceStatus.READY, WorkspaceStatus.CANCELLING) == 1
        ) {
            eventHub.completeAll(wsId, WorkspaceEventHub.EventType.CLOSED);
            cleanup(wsId);

            return;
        }

        if (workspaceRepository.existsByIdAndStatus(wsId, WorkspaceStatus.COMMITTING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "already committing");
        }
    }

    // ---------- internals ----------

    private void cleanup(Long wsId) {
        transactionTemplate.executeWithoutResult(_ -> {
            downloadLinkDataService.deleteAll(wsId);              // сначала дочерние
            sourceRepository.deleteAllByWorkspaceId(wsId);        // потом source
            workspaceRepository.setStatusById(wsId, WorkspaceStatus.IDLE);
        });
    }

    private long position(Long wsId, Long id) {
        return downloadLinkDataRepository.countBySource_Workspace_IdAndIdLessThan(wsId, id);
    }

    private Workspace createOrLoadExisting(UUID owner) {
        try {
            return workspaceRepository.saveAndFlush(Workspace.builder().owner(owner).build());
        } catch (DataIntegrityViolationException e) {
            return workspaceRepository.findFirstByOwner(owner).orElseThrow(() -> e);
        }
    }

    private static void validatePage(int page, int pageSize) {
        if (page < 1 || pageSize < 1 || pageSize > MAX_PAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "bad page params");
        }
    }

    private Workspace findOwned(Long id, UUID subject) {
        return workspaceRepository.findByIdAndOwner(id, subject)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "workspace with id `%s` not found".formatted(id)));
    }
}