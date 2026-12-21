package net.cpmusic.pipe.repository;

import jakarta.persistence.LockModeType;
import net.cpmusic.pipe.entity.DownloadLinkData;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DownloadLinkDataRepository extends JpaRepository<@NonNull DownloadLinkData, @NonNull Long> {

    Page<@NonNull DownloadLinkData> findAllBySource_Workspace_IdAndSource_Workspace_Owner(
            Long workspaceId, UUID owner, Pageable pageable);

    Page<@NonNull DownloadLinkData> findSliceBySource_Workspace_IdAndSource_Workspace_Owner(
            Long workspaceId, UUID owner, Pageable pageable);

    Optional<DownloadLinkData> findByIdAndSource_Workspace_Owner(Long id, UUID owner);

    @Query("""
        select d.source.workspace.id from DownloadLinkData d
        where d.id = :id and d.source.workspace.owner = :owner
        """)
    Optional<Long> findOwnedWorkspaceId(Long id, UUID owner);

    @Lock(LockModeType.PESSIMISTIC_READ)
    Optional<DownloadLinkData> findForShareById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<DownloadLinkData> findForUpdateById(Long id);

    @Query("select l.source.workspace.id from DownloadLinkData l where l.id = :id")
    Optional<Long> findWorkspaceIdById(Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
    select d.id from DownloadLinkData d
    where d.source.workspace.id = :workspaceId
    """)
    List<Long> findIdsForUpdateByWorkspaceId(Long workspaceId);

    boolean existsBySource_Workspace_IdAndSource_Workspace_Owner(Long workspaceId, UUID owner);

}