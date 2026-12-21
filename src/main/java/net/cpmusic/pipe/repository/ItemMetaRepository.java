package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.ItemMeta;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ItemMetaRepository extends JpaRepository<@NonNull ItemMeta, @NonNull Long> {

    @Query("""
            select m from ItemMeta m
            join m.item i
            join i.downloadLinkData d
            join d.source s
            join s.workspace w
            where m.id = :id
              and w.owner = :owner
            """)
    Optional<ItemMeta> findByIdAndOwner(Long id, UUID owner);

    @Query(value = """
            select m from ItemMeta m
            join m.item i
            join i.downloadLinkData d
            join d.source s
            join s.workspace w
            where w.id = :workspaceId
              and w.owner = :owner
            """,
            countQuery = """
            select count(m) from ItemMeta m
            join m.item i
            join i.downloadLinkData d
            join d.source s
            join s.workspace w
            where w.id = :workspaceId
              and w.owner = :owner
            """)
    Page<@NonNull ItemMeta> findAllByWorkspaceIdAndOwner(Long workspaceId,
                                                UUID owner,
                                                Pageable pageable);

    @Query("""
        select m from ItemMeta m
        join m.item i
        join i.downloadLinkData d
        join d.source s
        join s.workspace w
        where m.id in :ids
          and w.owner = :owner
        """)
    List<ItemMeta> findAllByIdInAndOwner(Collection<Long> ids, UUID owner);

    @Query("""
        select m from ItemMeta m
        join m.item i
        join i.downloadLinkData d
        join d.source s
        join s.workspace w
        where w.id = :workspaceId
          and w.owner = :owner
        """)
    Slice<ItemMeta> findSliceByWorkspaceIdAndOwner(Long workspaceId, UUID owner, Pageable pageable);

}