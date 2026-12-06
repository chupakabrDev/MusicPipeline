package net.cpmusic.pipe.resolver;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.SourceType;
import org.jspecify.annotations.NonNull;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ResolverManager {
    private final List<IResolver> resolvers;

    @NonNull
    public IResolver getResolver(@NonNull SourceType type) {
        return resolvers.stream()
                .filter(r -> r.supports(type))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("couldn't find a resolver for " + type.name()));
    }
}
