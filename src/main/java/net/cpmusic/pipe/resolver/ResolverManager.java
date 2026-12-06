package net.cpmusic.pipe.resolver;

import lombok.RequiredArgsConstructor;
import net.cpmusic.pipe.entity.SourceType;
import net.cpmusic.pipe.util.PipeResult;
import net.cpmusic.pipe.util.PipelineError;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class ResolverManager {
    private final List<IResolver> resolvers;

    public PipeResult<IResolver> getResolver(SourceType type) {
        return resolvers.stream()
                .filter(r -> r.supports(type))
                .findFirst()
                .map(PipeResult::success)
                .orElse(PipeResult.fail(new PipelineError.ResolverNotFoundError(type)));
    }
}
