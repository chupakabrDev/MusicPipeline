package net.cpmusic.pipe.pipeline;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.SourceType;

import java.util.List;

@RequiredArgsConstructor
public class PipeFinder<T extends MusicPipe> {
    private final List<T> all;
    private final String pipeName;

    public T get(SourceType type) {
        return all.stream()
                .filter(r -> r.supports(type))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("couldn't find a " + pipeName + " for " + type.name()));
    }

}
