package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.DownloadLinkData;
import net.cpmusic.pipe.entity.WorkspaceLinkCheck;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface WorkspaceLinkCheckRepository extends JpaRepository<@NonNull WorkspaceLinkCheck, @NonNull Long> {

    @Modifying
    @Query(value = """
        insert into WorkspaceLinkCheck (workspaceId, link)
        values (:workspaceId, :link)
        on conflict (workspaceId, link) do nothing
        """)
    int claim(Long workspaceId, String link);

    @Modifying
    @Query("""
            update WorkspaceLinkCheck c set c.downloadLinkData = :data
            where c.workspace.id = :workspaceId and c.link = :link
            """)
    void attach(Long workspaceId, String link, DownloadLinkData data);

}