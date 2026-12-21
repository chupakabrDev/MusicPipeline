package net.cpmusic.pipe.configuration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.Map;

@Getter
@Setter
@Component
@Validated
@ConfigurationProperties(prefix = "hitmo")
public class HitmoConfig {

    @NotBlank
    private String userAgent;

    @NotNull
    @Positive
    private Integer pageSize;

    @NotBlank
    private String downloadLinkSelector;

    private Map<String, String> headers;

    @NotNull
    @Positive
    private Integer maxRequests;

    @NotNull
    @DurationMin(millis = 100)
    private Duration period;

    @NotNull
    @NotBlank
    private String proxyHost;

    @Positive
    private int proxyPort;

}
