package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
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

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DownloadLinkDataService {

    private final ApplicationEventPublisher publisher;

    private final DownloadedItemRepository downloadedItemRepository;
    private final DownloadLinkDataRepository downloadLinkDataRepository;

    public Page<@NonNull LinkDataDto> getPage(@NonNull Long workspaceId, @NonNull UUID owner, @NonNull Pageable pageable) {
        return downloadLinkDataRepository
                .findAllBySource_Workspace_IdAndSource_Workspace_Owner(workspaceId, owner, pageable)
                .map(Mapping::toLinkDataDto);
    }

    public LinkDataDto getOne(@NonNull Long id, @NonNull UUID owner) {
        return Mapping.toLinkDataDto(findOwned(id, owner));
    }

    @Transactional
    public LinkDataDto delete(@NonNull Long id, @NonNull UUID owner) {
        var workspaceId = downloadLinkDataRepository.findOwnedWorkspaceId(id, owner)
                .orElseThrow(() -> notFound(id));
        var entity = downloadLinkDataRepository.findForUpdateById(id)
                .orElseThrow(() -> notFound(id));

        return removeWithItems(entity, workspaceId);
    }

    @Transactional
    public void delete(@NonNull Long id) {
        var workspaceId = downloadLinkDataRepository.findWorkspaceIdById(id).orElse(null);
        if (workspaceId == null)
            return;

        downloadLinkDataRepository.findForUpdateById(id)
                .ifPresent(entity -> removeWithItems(entity, workspaceId));
    }

    @Transactional
    public int deleteAll(Long workspaceId) {
        var linkIds = downloadLinkDataRepository.findIdsForUpdateByWorkspaceId(workspaceId);
        if (linkIds.isEmpty())
            return 0;

        var itemIds = downloadedItemRepository.findIdsByLinkDataIdIn(linkIds);
        if (!itemIds.isEmpty())
            downloadedItemRepository.deleteAllByIdInBatch(itemIds);

        downloadLinkDataRepository.deleteAllByIdInBatch(linkIds);

        if (!itemIds.isEmpty())
            publisher.publishEvent(new LinkDeletionCleanupListener.LinkDownloadedFilesRemovalEvent(workspaceId, itemIds));

        return linkIds.size();
    }

    private LinkDataDto removeWithItems(DownloadLinkData entity, Long workspaceId) {
        var dto = Mapping.toLinkDataDto(entity);

        var itemIds = downloadedItemRepository.findIdsByLinkDataId(entity.getId());
        downloadedItemRepository.deleteAllByIdInBatch(itemIds);
        downloadLinkDataRepository.delete(entity);

        publisher.publishEvent(new LinkDeletionCleanupListener.LinkDeletedEvent(workspaceId, entity.getId()));
        if (!itemIds.isEmpty())
            publisher.publishEvent(new LinkDeletionCleanupListener.LinkDownloadedFilesRemovalEvent(workspaceId, itemIds));

        return dto;
    }

    private DownloadLinkData findOwned(Long id, UUID owner) {
        return downloadLinkDataRepository
                .findByIdAndSource_Workspace_Owner(id, owner)
                .orElseThrow(() -> notFound(id));
    }

    private ResponseStatusException notFound(Long id) {
        return new ResponseStatusException(
                HttpStatus.NOT_FOUND, "download link data with id `%s` not found".formatted(id));
    }
}
