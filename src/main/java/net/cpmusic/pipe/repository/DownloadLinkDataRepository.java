package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.DownloadLinkData;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DownloadLinkDataRepository extends JpaRepository<@NonNull DownloadLinkData, @NonNull Integer> {
}