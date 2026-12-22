package net.cpmusic.pipe.service;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
public class WorkspaceEventHub {

    private static final Duration EMITTER_TIMEOUT = Duration.ofMinutes(30);

    /** [from, to) */
    public record Sub(Long wsId, long from, long to, SseEmitter emitter) {

        boolean contains(long id) {
            return id >= from && id < to;
        }

        // подписчики различаются по идентичности, а не по значению полей
        @Override
        public boolean equals(Object o) {
            return this == o;
        }

        @Override
        public int hashCode() {
            return System.identityHashCode(this);
        }
    }

    private final Map<Long, Set<Sub>> subs = new ConcurrentHashMap<>();

    Sub register(Long wsId, long from, long to) {
        var sub = new Sub(wsId, from, to, new SseEmitter(EMITTER_TIMEOUT.toMillis()));

        subs.compute(wsId, (_, set) -> {
            var result = set != null ? set : ConcurrentHashMap.<Sub>newKeySet();
            result.add(sub);
            return result;
        });
        log.debug("Registered subscriber of workspace {}, range=[{}, {})", wsId, from, to);

        Runnable cleanup = () -> remove(sub);
        sub.emitter().onCompletion(cleanup);
        sub.emitter().onTimeout(() -> {
            log.debug("SSE subscription of workspace {} timed out, range=[{}, {})", wsId, from, to);
            cleanup.run();
        });
        sub.emitter().onError(e -> {
            log.debug("SSE subscription of workspace {} failed, range=[{}, {}): {}", wsId, from, to, e.toString());
            cleanup.run();
        });
        return sub;
    }

    void send(Sub sub, EventType type, @NonNull Object data) {
        log.trace("Sending {} to subscriber of workspace {}, range=[{}, {})",
                type.getName(), sub.wsId(), sub.from(), sub.to());
        trySend(sub, SseEmitter.event()
                .name(type.getName())
                .data(data)
        );
    }

    void send(Sub sub, EventType type) {
        log.trace("Sending {} to subscriber of workspace {}, range=[{}, {})",
                type.getName(), sub.wsId(), sub.from(), sub.to());
        trySend(sub, SseEmitter.event()
                .name(type.getName())
                .data("{}")
        );
    }

    void publish(Long wsId, Long pos, EventType type, Object dto) {
        var recipients = subs.getOrDefault(wsId, Set.of()).stream()
                .filter(s -> s.contains(pos))
                .toList();

        log.debug("Publishing {} at position {} of workspace {} to {} subscriber(s)",
                type.getName(), pos, wsId, recipients.size());
        recipients.forEach(s -> send(s, type, dto));
    }

    void complete(Sub sub, EventType type) {
        log.debug("Completing subscriber of workspace {} with {}, range=[{}, {})",
                sub.wsId(), type.getName(), sub.from(), sub.to());
        send(sub, type);
        remove(sub);
        sub.emitter().complete();
    }

    void completeAll(Long wsId, EventType type) {
        var targets = new ArrayList<>(subs.getOrDefault(wsId, Set.of()));
        log.debug("Completing {} subscriber(s) of workspace {} with {}", targets.size(), wsId, type.getName());
        targets.forEach(s -> complete(s, type));
    }

    @Scheduled(fixedRate = 20_000)
    void heartbeat() {
        if (log.isTraceEnabled())
            log.trace("SSE heartbeat: {} subscriber(s) in {} workspace(s)",
                    subs.values().stream().mapToInt(Set::size).sum(), subs.size());

        subs.values().forEach(set ->
                set.forEach(s -> trySend(s, SseEmitter.event().comment("ping"))));
    }

    private void trySend(Sub sub, SseEmitter.SseEventBuilder event) {
        try {
            sub.emitter().send(event);
        } catch (Exception e) {
            log.debug("SSE send failed, dropping subscriber of workspace {}", sub.wsId(), e);
            remove(sub);
            sub.emitter().completeWithError(e);
        }
    }

    private void remove(Sub sub) {
        var removed = new boolean[1];
        subs.computeIfPresent(sub.wsId(), (_, set) -> {
            removed[0] = set.remove(sub);
            return set.isEmpty() ? null : set;
        });

        // remove вызывается повторно из колбэков эмиттера, логируем только фактическое удаление
        if (removed[0])
            log.debug("Removed subscriber of workspace {}, range=[{}, {})", sub.wsId(), sub.from(), sub.to());
    }

    @Getter
    @RequiredArgsConstructor
    public enum EventType {
        PAGE_DONE("page-done"),
        CLOSED("closed"),
        ITEM_READY("item-ready"),
        LINK_READY("link-ready"),
        ITEM_DELETE("item_delete");

        private final String name;
    }
}