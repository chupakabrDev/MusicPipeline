package net.cpmusic.pipe.service;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.dto.Mapping;
import net.cpmusic.pipe.dto.WorkspaceDto;
import net.cpmusic.pipe.entity.Workspace;
import net.cpmusic.pipe.entity.WorkspaceStatus;
import net.cpmusic.pipe.repository.WorkspaceRepository;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class WorkspaceService {

    private final WorkspaceRepository workspaceRepository;

    public WorkspaceDto getOrCreate(@NonNull String subject) {
        var owner = UUID.fromString(subject);

        var workspace = workspaceRepository.findFirstByOwner(owner)
                .orElseGet(() -> workspaceRepository.save(
                        Workspace.builder().owner(owner).build()
                ));

        return Mapping.toWorkspaceDto(workspace);
    }

    @Transactional
    public Workspace startWork(Long id, String subject) {
        var ws = findOwned(id, subject);

        if (workspaceRepository.switchStatus(id, WorkspaceStatus.IDLE, WorkspaceStatus.BUSY) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "the workspace is working");
        }

        ws.setStatus(WorkspaceStatus.BUSY);
        return ws;
    }

    public WorkspaceDto findOwnedDto(@NonNull Long id, @NonNull String subject) {
        return Mapping.toWorkspaceDto(findOwned(id, subject));
    }

    public Workspace findOwned(@NonNull Long id, @NonNull String subject) {
        var owner = UUID.fromString(subject);

        return workspaceRepository.findByIdAndOwner(id, owner)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND, "workspace with id `%s` not found".formatted(id)));
    }

    void commit() {
        // sse clsoe
        // send metadata to storage service
        // move files to persist
        // cleanup workspace: delete files, delete entities from db, set idle status
    }

}
