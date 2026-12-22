package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.dto.LinkDataDto;
import net.cpmusic.pipe.dto.Mapping;
import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.repository.DownloadLinkDataRepository;
import net.cpmusic.pipe.repository.DownloadedItemRepository;
import org.jspecify.annotations.NonNull;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DownloadLinkDataService {

    private final ApplicationEventPublisher publisher;

    private final DownloadedItemRepository downloadedItemRepository;
    private final DownloadLinkDataRepository downloadLinkDataRepository;

    public Page<@NonNull LinkDataDto> getPage(@NonNull Long workspaceId, @NonNull UUID owner, @NonNull Pageable pageable) {
        log.debug("Loading links of workspace {} for owner {}: {}", workspaceId, owner, pageable);

        var page = downloadLinkDataRepository
                .findAllBySource_Workspace_IdAndSource_Workspace_Owner(workspaceId, owner, pageable)
                .map(Mapping::toLinkDataDto);

        log.debug("Loaded {} of {} link(s) for workspace {}",
                page.getNumberOfElements(), page.getTotalElements(), workspaceId);
        return page;
    }

    public LinkDataDto getOne(@NonNull Long id, @NonNull UUID owner) {
        log.debug("Loading link {} for owner {}", id, owner);
        return Mapping.toLinkDataDto(findOwned(id, owner));
    }

    @Transactional
    public LinkDataDto delete(@NonNull Long id, @NonNull UUID owner) {
        log.info("Delete requested for link {} by owner {}", id, owner);

        var workspaceId = downloadLinkDataRepository.findOwnedWorkspaceId(id, owner)
                .orElseThrow(() -> {
                    log.warn("Delete rejected: link {} not found for owner {}", id, owner);
                    return notFound(id);
                });
        var entity = downloadLinkDataRepository.findForUpdateById(id)
                .orElseThrow(() -> {
                    log.warn("Delete rejected: link {} of workspace {} disappeared before it could be locked",
                            id, workspaceId);
                    return notFound(id);
                });

        return removeWithItems(entity, workspaceId);
    }

    @Transactional
    public void delete(@NonNull Long id) {
        log.debug("Internal delete requested for link {}", id);

        var workspaceId = downloadLinkDataRepository.findWorkspaceIdById(id).orElse(null);
        if (workspaceId == null) {
            log.debug("Delete of link {} skipped: not found", id);
            return;
        }

        downloadLinkDataRepository.findForUpdateById(id)
                .ifPresentOrElse(
                        entity -> removeWithItems(entity, workspaceId),
                        () -> log.debug("Delete of link {} skipped: already removed", id));
    }

    @Transactional
    public int deleteAll(Long workspaceId) {
        log.debug("Deleting all links of workspace {}", workspaceId);

        var linkIds = downloadLinkDataRepository.findIdsForUpdateByWorkspaceId(workspaceId);
        if (linkIds.isEmpty()) {
            log.debug("No links to delete in workspace {}", workspaceId);
            return 0;
        }

        var itemIds = downloadedItemRepository.findIdsByLinkDataIdIn(linkIds);
        if (!itemIds.isEmpty())
            downloadedItemRepository.deleteAllByIdInBatch(itemIds);

        downloadLinkDataRepository.deleteAllByIdInBatch(linkIds);

        if (!itemIds.isEmpty()) {
            log.debug("Publishing file removal event for workspace {}: {} item(s)", workspaceId, itemIds.size());
            publisher.publishEvent(new LinkDeletionCleanupListener.LinkDownloadedFilesRemovalEvent(workspaceId, itemIds));
        }

        log.info("Deleted {} link(s) and {} downloaded item(s) of workspace {}",
                linkIds.size(), itemIds.size(), workspaceId);
        return linkIds.size();
    }

    private LinkDataDto removeWithItems(DownloadLinkData entity, Long workspaceId) {
        var dto = Mapping.toLinkDataDto(entity);

        var itemIds = downloadedItemRepository.findIdsByLinkDataId(entity.getId());
        downloadedItemRepository.deleteAllByIdInBatch(itemIds);
        downloadLinkDataRepository.delete(entity);

        log.debug("Publishing deletion events for link {} of workspace {}", entity.getId(), workspaceId);
        publisher.publishEvent(new LinkDeletionCleanupListener.LinkDeletedEvent(workspaceId, entity.getId()));
        if (!itemIds.isEmpty())
            publisher.publishEvent(new LinkDeletionCleanupListener.LinkDownloadedFilesRemovalEvent(workspaceId, itemIds));

        log.info("Deleted link {} and {} downloaded item(s) of workspace {}",
                entity.getId(), itemIds.size(), workspaceId);
        return dto;
    }

    private DownloadLinkData findOwned(Long id, UUID owner) {
        return downloadLinkDataRepository
                .findByIdAndSource_Workspace_Owner(id, owner)
                .orElseThrow(() -> {
                    log.warn("Link {} not found for owner {}", id, owner);
                    return notFound(id);
                });
    }

    private ResponseStatusException notFound(Long id) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "download link data with id `%s` not found".formatted(id));
    }
}