package net.cpmusic.pipe.repository;

import net.cpmusic.pipe.entity.DownloadedItem;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DownloadedItemRepository extends JpaRepository<@NonNull DownloadedItem, @NonNull Long> {
}