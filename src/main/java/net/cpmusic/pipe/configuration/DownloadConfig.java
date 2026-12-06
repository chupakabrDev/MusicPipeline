package net.cpmusic.pipe.configuration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(prefix = "download")
public class DownloadConfig {

    @NotBlank
    @Size(min = 3)
    private String downloadDir;

    @NotNull
    @DurationMin(seconds = 1)
    private Duration connectTimeout;

    @NotNull
    @DurationMin(seconds = 1)
    private Duration requestTimeout;

}
