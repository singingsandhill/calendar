package me.singingsandhill.calendar.datedate.presentation.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record MenuCreateRequest(
        @NotBlank(message = "{validation.menu.name.required}")
        @Size(max = 100, message = "{validation.menu.name.size}")
        String name,

        @Size(max = 500, message = "{validation.menu.url.size}")
        @Pattern(
                regexp = "^(\\s*|\\s*https?://[^\\s/\\x00-\\x1F\\x7F][^\\s\\x00-\\x1F\\x7F]*\\s*)$",
                flags = Pattern.Flag.CASE_INSENSITIVE,
                message = "{validation.menu.url.scheme}"
        )
        String url
) {
}
