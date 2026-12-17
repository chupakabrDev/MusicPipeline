package net.cpmusic.pipe.dto;

import java.util.UUID;

/**
 * DTO for {@link net.cpmusic.pipe.entity.Workspace}
 */
public record WorkspaceDto(Long id, UUID owner) {
}