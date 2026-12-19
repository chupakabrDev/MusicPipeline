package net.cpmusic.pipe.controller;

import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.dto.ItemMetaResponseDto;
import net.cpmusic.pipe.service.ItemMetaService;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.PagedModel;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.util.Map;

@RestController
@RequestMapping("/api/pipe/item")
@RequiredArgsConstructor
public class ItemMetaController {

    private final ItemMetaService itemMetaService;

    @GetMapping("/{id}")
    public ItemMetaResponseDto getOne(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt) {
        return itemMetaService.getOne(id, Util.subject(jwt));
    }

    @GetMapping("/workspace/{ws}")
    public PagedModel<@NonNull ItemMetaResponseDto> getAll(
            @PathVariable("ws") Long workspaceId,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable,
            @AuthenticationPrincipal Jwt jwt
    ) {
        return new PagedModel<>(itemMetaService.getPage(workspaceId, Util.subject(jwt), pageable));
    }

    @PatchMapping("/{id}")
    public ItemMetaResponseDto patch(@PathVariable Long id, @AuthenticationPrincipal Jwt jwt, @RequestBody JsonNode patchNode) {
        return itemMetaService.patchOne(id, Util.subject(jwt), patchNode);
    }

    @PatchMapping
    public ItemMetaService.PatchManyResult patchMany(
            @AuthenticationPrincipal Jwt jwt,
            @RequestBody @Size(min = 1, max = 100) Map<Long, JsonNode> patches) {
        return itemMetaService.patchMany(Util.subject(jwt), patches);
    }
}
