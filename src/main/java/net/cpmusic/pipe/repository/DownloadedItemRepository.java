package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.DownloadedItem;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface DownloadedItemRepository extends JpaRepository<@NonNull DownloadedItem, @NonNull Long> {
    List<DownloadedItem> findByDownloadLinkData_Id(Long id);

    @Query("select i.id from DownloadedItem i where i.downloadLinkData.id = :linkDataId")
    List<Long> findIdsByLinkDataId(@Param("linkDataId") Long linkDataId);

    @Query("""
    select i.id from DownloadedItem i
    where i.downloadLinkData.id in :linkIds
    """)
    List<Long> findIdsByLinkDataIdIn(Collection<Long> linkIds);

}