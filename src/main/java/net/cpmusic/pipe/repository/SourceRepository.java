package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.Source;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceRepository extends JpaRepository<@NonNull Source, @NonNull Long> {
    void deleteAllByWorkspaceId(Long workspaceId);
}