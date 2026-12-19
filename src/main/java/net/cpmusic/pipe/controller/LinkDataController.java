package net.cpmusic.pipe.controller;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.dto.LinkDataDto;
import net.cpmusic.pipe.service.DownloadLinkDataService;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;


@RestController
@RequestMapping("/api/pipe/link")
@RequiredArgsConstructor
public class LinkDataController {

    private final DownloadLinkDataService linkDataService;

    @GetMapping("/workspace/{ws}")
    public PagedModel<@NonNull LinkDataDto> getLinksData(
            @PathVariable("ws") Long workspaceId,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return new PagedModel<>(linkDataService.getPage(workspaceId, Util.subject(jwt), pageable));
    }

    @GetMapping("/{id}")
    public LinkDataDto getOne(
            @PathVariable("id") Long id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return linkDataService.getOne( id, Util.subject((jwt)) );
    }

    @DeleteMapping("/{id}")
    public LinkDataDto delete(
            @PathVariable("id") Long id,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return linkDataService.delete( id, Util.subject((jwt)) );
    }

}