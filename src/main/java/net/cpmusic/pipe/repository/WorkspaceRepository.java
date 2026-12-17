package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.entity.WorkspaceStatus;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface WorkspaceRepository extends JpaRepository<@NonNull Workspace, @NonNull Long> {
    Optional<Workspace> findFirstByOwner(UUID owner);

    Optional<Workspace> findByIdAndOwner(Long id, UUID owner);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
    update Workspace w set w.status = :to
    where w.id = :id and w.status = :from
    """)
    int switchStatus(@Param("id") Long id,
                     @Param("from") WorkspaceStatus idle,
                     @Param("to") WorkspaceStatus busy);
}