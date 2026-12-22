package net.cpmusic.pipe.service;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.cpmusic.pipe.dto.ItemMetaRequestDto;
import net.cpmusic.pipe.dto.ItemMetaResponseDto;
import net.cpmusic.pipe.entity.ItemMeta;
import net.cpmusic.pipe.repository.ItemMetaRepository;
import org.jspecify.annotations.NonNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DatabindException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static java.util.function.Function.identity;
import static java.util.stream.Collectors.toMap;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

@Slf4j
@Service
@RequiredArgsConstructor
public class ItemMetaService {

    private static final Set<String> PATCHABLE = Set.of("cutFrom", "cutTo", "user");

    private final ItemMetaRepository repository;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    // ---------- queries ----------

    @NonNull
    @Transactional(readOnly = true)
    public ItemMetaResponseDto getOne(Long id, UUID owner) {
        log.debug("Loading meta of item {} for owner {}", id, owner);
        return ItemMetaResponseDto.from(findOwned(id, owner));
    }

    @NonNull
    @Transactional(readOnly = true)
    public Page<@NonNull ItemMetaResponseDto> getPage(Long workspaceId, UUID owner, Pageable pageable) {
        log.debug("Loading item meta of workspace {} for owner {}: {}", workspaceId, owner, pageable);

        var page = repository.findAllByWorkspaceIdAndOwner(workspaceId, owner, pageable)
                .map(ItemMetaResponseDto::from);

        log.debug("Loaded {} of {} item meta(s) for workspace {}",
                page.getNumberOfElements(), page.getTotalElements(), workspaceId);
        return page;
    }

    // ---------- commands ----------

    @NonNull
    @Transactional
    public ItemMetaResponseDto patchOne(Long id, UUID owner, JsonNode patch) {
        log.debug("Patch requested for item {} by owner {}", id, owner);
        var meta = findOwned(id, owner);

        var errors = applyPatch(meta, patch);
        if (!errors.isEmpty()) {
            log.warn("Patch rejected for item {}: {} error(s)", id, errors.size());
            log.debug("Patch errors for item {}: {}", id, errors);
            throw new ResponseStatusException(BAD_REQUEST, String.join("; ", errors));
        }

        log.info("Patch applied to item {} by owner {}", id, owner);
        return ItemMetaResponseDto.from(meta);
    }

    @NonNull
    @Transactional
    public PatchManyResult patchMany(UUID owner, Map<Long, JsonNode> patches) {
        log.debug("Bulk patch requested by owner {}: {} item(s)", owner, patches.size());

        var metas = repository.findAllByIdInAndOwner(patches.keySet(), owner).stream()
                .collect(toMap(ItemMeta::getId, identity()));

        var updated = new LinkedHashMap<Long, ItemMetaResponseDto>();
        var failed = new LinkedHashMap<Long, List<String>>();

        for (var entry : patches.entrySet()) {
            var id = entry.getKey();
            var meta = metas.get(id);

            var errors = meta == null
                    ? List.of("not found")
                    : applyPatch(meta, entry.getValue());

            if (errors.isEmpty()) {
                updated.put(id, ItemMetaResponseDto.from(meta));
            } else {
                log.debug("Patch rejected for item {}: {}", id, errors);
                failed.put(id, errors);
            }
        }

        if (!failed.isEmpty())
            log.warn("Bulk patch by owner {}: {} item(s) rejected, ids {}", owner, failed.size(), failed.keySet());
        log.info("Bulk patch by owner {} finished: updated={}, failed={}", owner, updated.size(), failed.size());

        return new PatchManyResult(updated, failed);
    }

    // ---------- patch pipeline ----------

    /** Возвращает список ошибок; пустой список означает, что патч применён. */
    private List<String> applyPatch(ItemMeta meta, JsonNode patch) {
        var errors = checkShape(patch);
        if (!errors.isEmpty()) return errors;

        // DTO, предзаполненный текущими значениями сущности
        var dto = ItemMetaRequestDto.from(meta);

        errors = mergeInto(dto, patch);
        if (!errors.isEmpty()) return errors;

        errors = validate(dto);
        if (!errors.isEmpty()) return errors;

        dto.applyTo(meta);
        return List.of();
    }

    private List<String> checkShape(JsonNode patch) {
        if (patch == null || !patch.isObject())
            return List.of("patch must be a JSON object");

        var unknown = new TreeSet<>(patch.propertyNames());
        unknown.removeAll(PATCHABLE);
        if (!unknown.isEmpty())
            return List.of("fields not allowed: " + unknown);

        if (patch.has("user") && !patch.get("user").isObject())
            return List.of("user must be an object");

        return List.of();
    }

    private List<String> mergeInto(ItemMetaRequestDto dto, JsonNode patch) {
        try {
            objectMapper.readerForUpdating(dto)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(patch);
            return List.of();
        } catch (DatabindException e) {
            return List.of("invalid value: " + e.getOriginalMessage());
        } catch (JacksonException e) {
            log.debug("Failed to read patch body", e);
            return List.of("invalid patch body");
        }
    }

    private List<String> validate(ItemMetaRequestDto dto) {
        return validator.validate(dto).stream()
                .map(this::format)
                .sorted()
                .toList();
    }

    private String format(ConstraintViolation<?> v) {
        return v.getPropertyPath() + ": " + v.getMessage();
    }

    // ---------- helpers ----------

    private ItemMeta findOwned(Long id, UUID owner) {
        return repository.findByIdAndOwner(id, owner)
                .orElseThrow(() -> {
                    log.warn("Meta of item {} not found for owner {}", id, owner);
                    return new ResponseStatusException(
                            NOT_FOUND, "meta for item with id `%s` not found".formatted(id));
                });
    }

    public record PatchManyResult(
            Map<Long, ItemMetaResponseDto> updated,
            Map<Long, List<String>> failed) {}
}