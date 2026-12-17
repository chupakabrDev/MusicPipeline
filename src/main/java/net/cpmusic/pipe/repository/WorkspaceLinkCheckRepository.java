package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.entity.WorkspaceLinkCheck;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface WorkspaceLinkCheckRepository extends JpaRepository<@NonNull WorkspaceLinkCheck, @NonNull Long> {

    @Modifying
    @Query("""
    insert into WorkspaceLinkCheck (workspace, link)
    values (:workspace, :link)
    on conflict (workspace, link) do nothing
    """)
    int claim(Workspace workspace, String link);

    @Modifying
    @Query("""
    update WorkspaceLinkCheck c
    set c.downloadLinkData = :data
    where c.workspace = :workspace
      and c.link = :link
    """)
    void attach(Workspace workspace, String link, DownloadLinkData data);

}