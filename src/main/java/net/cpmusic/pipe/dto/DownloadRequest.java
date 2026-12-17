package net.cpmusic.pipe.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

public record DownloadRequest(
        @NotEmpty Set<@NotBlank String> urls
) {
}
